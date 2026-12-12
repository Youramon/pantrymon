package com.youramon.pantryramon.data

import androidx.room.withTransaction
import com.youramon.pantryramon.data.db.ChefMessageDao
import com.youramon.pantryramon.data.db.ChefMessageEntity
import com.youramon.pantryramon.data.db.PantryDatabase
import com.youramon.pantryramon.model.ChefMessage
import com.youramon.pantryramon.model.ProposalStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

interface ChefDataSource {
    val messages: Flow<List<ChefMessage>>
    suspend fun getAll(): List<ChefMessage>
    suspend fun upsert(message: ChefMessage)
    suspend fun clearAll()
}

class RoomChefDataSource(
    private val db: PantryDatabase,
    private val dao: ChefMessageDao = db.chefMessageDao()
) : ChefDataSource {
    override val messages: Flow<List<ChefMessage>> = dao.observeAll().map { list ->
        list.map { it.toModel() }
    }

    override suspend fun getAll(): List<ChefMessage> = dao.getAll().map { it.toModel() }

    override suspend fun upsert(message: ChefMessage) {
        dao.upsert(ChefMessageEntity.fromModel(message))
    }

    override suspend fun clearAll() {
        db.withTransaction { dao.clearAll() }
    }
}

class ChefRepository(private val source: ChefDataSource) {
    private val mutex = Mutex()

    val messages: Flow<List<ChefMessage>> = source.messages

    suspend fun snapshot(): List<ChefMessage> = source.getAll()

    suspend fun append(message: ChefMessage) {
        mutex.withLock {
            source.upsert(message)
        }
    }

    suspend fun updateMessage(messageId: UUID, transform: (ChefMessage) -> ChefMessage) {
        mutex.withLock {
            val target = source.getAll().firstOrNull { it.id == messageId } ?: return
            source.upsert(transform(target))
        }
    }

    suspend fun updateMealProposalStatus(
        messageId: UUID,
        proposalId: String,
        status: ProposalStatus,
        deductedFromPantry: Boolean? = null,
        sentToFudAi: Boolean? = null,
        missingAddedToShopping: Boolean? = null
    ) {
        updateMessage(messageId) { msg ->
            msg.copy(
                mealProposals = msg.mealProposals.map { prop ->
                    if (prop.id != proposalId) prop
                    else prop.copy(
                        status = status,
                        deductedFromPantry = deductedFromPantry ?: prop.deductedFromPantry,
                        sentToFudAi = sentToFudAi ?: prop.sentToFudAi,
                        missingAddedToShopping = missingAddedToShopping ?: prop.missingAddedToShopping
                    )
                }
            )
        }
    }

    suspend fun updatePantryProposalStatus(
        messageId: UUID,
        proposalId: String,
        status: ProposalStatus
    ) {
        updateMessage(messageId) { msg ->
            msg.copy(
                pantryProposals = msg.pantryProposals.map {
                    if (it.id == proposalId) it.copy(status = status) else it
                }
            )
        }
    }

    suspend fun updateShoppingProposalStatus(
        messageId: UUID,
        proposalId: String,
        status: ProposalStatus
    ) {
        updateMessage(messageId) { msg ->
            msg.copy(
                shoppingProposals = msg.shoppingProposals.map {
                    if (it.id == proposalId) it.copy(status = status) else it
                }
            )
        }
    }

    suspend fun updatePreferenceProposalStatus(
        messageId: UUID,
        proposalId: String,
        status: ProposalStatus
    ) {
        updateMessage(messageId) { msg ->
            msg.copy(
                preferenceProposals = msg.preferenceProposals.map {
                    if (it.id == proposalId) it.copy(status = status) else it
                }
            )
        }
    }

    suspend fun clearAll() {
        mutex.withLock {
            source.clearAll()
        }
    }
}
