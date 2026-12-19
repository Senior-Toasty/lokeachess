package com.lokeachess.core.database.repertoire

import androidx.room.ColumnInfo

/** One row of the overview aggregate: the counts of a repertoire in a single query. */
data class RepertoireProgressCounts(
    val repertoireId: Long,
    val total: Int,
    val catalog: Int,
    val custom: Int,
    val studied: Int,
    val favourites: Int,
    val lastStudied: Long?,
)

/** One row of the per-state aggregate, so the overview does not load the lines themselves. */
data class RepertoireStateCount(
    val repertoireId: Long,
    @ColumnInfo(name = "state") val state: String,
    val count: Int,
)
