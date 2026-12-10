package com.example.resqmesh.data.repository

import android.content.Context
import android.util.Log
import com.example.resqmesh.data.database.AppDatabase
import com.example.resqmesh.data.database.MessageEntity
import com.example.resqmesh.domain.models.ChatMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

object ChatRepository {
    private var database: AppDatabase? = null
    private val repositoryScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val _allMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val allMessages: StateFlow<List<ChatMessage>> = _allMessages.asStateFlow()

    private val _emergencyEvents = MutableSharedFlow<ChatMessage>(extraBufferCapacity = 1)
    val emergencyEvents = _emergencyEvents.asSharedFlow()

    // Explicit store-and-forward pending queue (Only messages that actually failed delivery)
    private val pendingStoreAndForward = ConcurrentHashMap<String, ChatMessage>()

    fun init(context: Context) {
        if (database == null) {
            Log.d("ChatRepository", "Initializing Database...")
            database = AppDatabase.getInstance(context)

            repositoryScope.launch {
                database?.messageDao()?.getAllMessages()?.collect { entities ->
                    Log.d("ChatRepository", "Loaded ${entities.size} messages from DB")
                    _allMessages.value = entities.map { it.toDomainModel() }
                }
            }
        }
    }

    suspend fun isMessageNew(messageId: String): Boolean {
        val db = database ?: return true
        return !db.messageDao().hasMessage(messageId)
    }

    fun markMessagePending(message: ChatMessage) {
        if (message.ttl > 1) {
            pendingStoreAndForward[message.messageId] = message
            Log.d("ChatRepository", "Message ${message.messageId} marked pending store-and-forward.")
        }
    }

    fun markMessageDelivered(messageId: String) {
        pendingStoreAndForward.remove(messageId)
        Log.d("ChatRepository", "Message $messageId marked delivered.")
    }

    fun addMessage(message: ChatMessage) {
        val db = database
        if (db == null) {
            Log.e("ChatRepository", "Cannot add message: Database not initialized!")
            val currentList = _allMessages.value.toMutableList()
            currentList.add(message)
            _allMessages.value = currentList
            return
        }

        repositoryScope.launch {
            try {
                db.messageDao().insertMessage(MessageEntity.fromDomainModel(message))
                Log.d("ChatRepository", "Message saved to DB: ${message.messageId}")

                if (message.isEmergency && !message.isFromMe) {
                    _emergencyEvents.emit(message)
                }
            } catch (e: Exception) {
                Log.e("ChatRepository", "Error saving message: ${e.message}")
            }
        }
    }

    fun getMessagesForPeer(peerId: String): Flow<List<ChatMessage>> {
        return database?.messageDao()?.getMessagesWithPeer(peerId)?.map { list ->
            list.map { it.toDomainModel() }
        } ?: flowOf(emptyList())
    }

    fun getPendingStoreAndForwardMessages(): List<ChatMessage> {
        val now = System.currentTimeMillis()
        val oneHourAgo = now - (60 * 60 * 1000)
        return pendingStoreAndForward.values.filter { msg ->
            msg.ttl > 1 && msg.timestamp > oneHourAgo
        }
    }

    fun clearChatWithPeer(peerId: String, peerName: String = "") {
        val db = database
        repositoryScope.launch {
            try {
                if (db != null) {
                    db.messageDao().deleteMessagesWithPeer(peerId, peerName)
                }
                _allMessages.value = _allMessages.value.filter { msg ->
                    if (peerId == "BROADCAST" || peerName == "BROADCAST") {
                        msg.destinationId != "BROADCAST"
                    } else {
                        val matchesPeerId = msg.senderId.equals(peerId, ignoreCase = true) || msg.destinationId.equals(peerId, ignoreCase = true)
                        val matchesPeerName = peerName.isNotBlank() && (msg.senderId.equals(peerName, ignoreCase = true) || msg.destinationId.equals(peerName, ignoreCase = true))
                        !matchesPeerId && !matchesPeerName
                    }
                }
                Log.d("ChatRepository", "Cleared chat history for peerId=$peerId, peerName=$peerName")
            } catch (e: Exception) {
                Log.e("ChatRepository", "Error clearing chat with $peerId/$peerName: ${e.message}")
            }
        }
    }

    fun clearAllMessages() {
        val db = database
        repositoryScope.launch {
            try {
                if (db != null) {
                    db.messageDao().deleteAllMessages()
                }
                _allMessages.value = emptyList()
                pendingStoreAndForward.clear()
                Log.d("ChatRepository", "Cleared ALL chat history from DB")
            } catch (e: Exception) {
                Log.e("ChatRepository", "Error clearing all messages: ${e.message}")
            }
        }
    }
}
