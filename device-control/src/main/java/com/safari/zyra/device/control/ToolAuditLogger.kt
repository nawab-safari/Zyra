package com.safari.zyra.device.control

import com.safari.zyra.core.data.audit.ActionLogDao
import com.safari.zyra.core.data.audit.ActionLogEntity
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@Singleton
class ToolAuditLogger private constructor(
    private val dao: ActionLogDao?
) {
    @Inject
    constructor(dao: ActionLogDao) : this(dao as ActionLogDao?)

    constructor() : this(null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutableEntries = MutableStateFlow<List<ToolAuditEntry>>(emptyList())
    val entries: StateFlow<List<ToolAuditEntry>> = mutableEntries.asStateFlow()

    init {
        if (dao != null) {
            scope.launch {
                runCatching {
                    dao.observeRecent(200).collect { entities ->
                        mutableEntries.value = entities.map { entity ->
                            ToolAuditEntry(
                                id = entity.entryId,
                                toolName = entity.toolName,
                                argumentsSummary = entity.argumentsSummary,
                                result = when (entity.status) {
                                    "SUCCESS" -> ToolResult.Success(entity.detail)
                                    "NEEDS_USER_ACTION" -> ToolResult.NeedsUserAction(entity.detail, entity.entryId)
                                    "DENIED" -> ToolResult.Denied(entity.detail)
                                    else -> ToolResult.Failed(entity.detail)
                                },
                                occurredAt = entity.occurredAt
                            )
                        }
                    }
                }
            }
        }
    }

    fun record(entry: ToolAuditEntry) {
        mutableEntries.value = (listOf(entry) + mutableEntries.value.filterNot { it.id == entry.id }).take(200)
        if (dao != null) {
            val status = when (entry.result) {
                is ToolResult.Success -> "SUCCESS"
                is ToolResult.NeedsUserAction -> "NEEDS_USER_ACTION"
                is ToolResult.Denied -> "DENIED"
                is ToolResult.Failed -> "FAILED"
            }
            scope.launch {
                runCatching {
                    dao.upsert(
                        ActionLogEntity(
                            entryId = entry.id,
                            toolName = entry.toolName,
                            argumentsSummary = entry.argumentsSummary,
                            status = status,
                            detail = entry.result.detail.take(500),
                            occurredAt = entry.occurredAt
                        )
                    )
                }
            }
        }
    }

    fun clear() {
        mutableEntries.value = emptyList()
        if (dao != null) {
            scope.launch { runCatching { dao.clearAll() } }
        }
    }
}
