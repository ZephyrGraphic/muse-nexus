package com.zephyrgraphic.musenexus.data.repository

import com.zephyrgraphic.musenexus.data.local.ProxyPoolDao
import com.zephyrgraphic.musenexus.data.local.ProxyPoolEntity
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProxyPoolRepository @Inject constructor(
    private val dao: ProxyPoolDao
) {
    fun observePools(): Flow<List<ProxyPoolEntity>> = dao.observePools()

    suspend fun getPoolsOnce(): List<ProxyPoolEntity> = dao.getPoolsOnce()

    suspend fun getPoolsMapOnce(): Map<String, ProxyPoolEntity> =
        dao.getPoolsOnce().associateBy { it.id }

    suspend fun getPoolById(id: String): ProxyPoolEntity? = dao.getPoolById(id)

    suspend fun savePool(
        id: String? = null,
        name: String,
        nodesText: String,
        dynamicRotation: Boolean
    ): ProxyPoolEntity {
        val existing = id?.let { dao.getPoolById(it) }
        val entity = ProxyPoolEntity(
            id = existing?.id ?: UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { "Proxy Pool" },
            nodesText = nodesText.trim(),
            dynamicRotation = dynamicRotation,
            lastTestSummary = existing?.lastTestSummary,
            updatedAt = System.currentTimeMillis()
        )
        dao.upsert(entity)
        return entity
    }

    suspend fun updateTestSummary(id: String, summary: String?) {
        dao.updateTestSummary(id, summary, System.currentTimeMillis())
    }

    suspend fun deletePool(id: String) {
        dao.deleteById(id)
    }
}
