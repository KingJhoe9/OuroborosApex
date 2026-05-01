package com.ouroboros.apex.memory

import android.content.Context
import android.util.Log
import androidx.room.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * ╔══════════════════════════════════════════════════════════╗
 * ║  ENGRAM MEMORY — Long-Term Knowledge Graph              ║
 * ║  Adjacency list graph in SQLite. Persons, projects,     ║
 * ║  trades, habits, dates — all typed and queryable.       ║
 * ╚══════════════════════════════════════════════════════════╝
 */
object EngramMemory {

    private const val TAG = "EngramMemory"

    @Entity(tableName = "engram_nodes")
    data class EngramNode(
        @PrimaryKey(autoGenerate = true) val id: Long = 0,
        val label: String,          // "Person", "Trade", "Project", "Habit", "Date", "UserNote"
        val properties: String,     // JSON string of key-value pairs
        val createdAt: Long = System.currentTimeMillis(),
        val updatedAt: Long = System.currentTimeMillis()
    )

    @Entity(
        tableName = "engram_edges",
        foreignKeys = [
            ForeignKey(entity = EngramNode::class, parentColumns = ["id"], childColumns = ["fromId"]),
            ForeignKey(entity = EngramNode::class, parentColumns = ["id"], childColumns = ["toId"])
        ],
        indices = [Index("fromId"), Index("toId")]
    )
    data class EngramEdge(
        @PrimaryKey(autoGenerate = true) val id: Long = 0,
        val fromId: Long,
        val toId: Long,
        val relation: String,       // "succeeded_with", "associated_with", "scheduled_on", etc.
        val weight: Float = 1.0f,
        val createdAt: Long = System.currentTimeMillis()
    )

    @Dao
    interface EngramDao {
        @Insert(onConflict = OnConflictStrategy.REPLACE)
        suspend fun insertNode(node: EngramNode): Long

        @Insert(onConflict = OnConflictStrategy.REPLACE)
        suspend fun insertEdge(edge: EngramEdge): Long

        @Query("SELECT * FROM engram_nodes WHERE label = :label")
        suspend fun getNodesByLabel(label: String): List<EngramNode>

        @Query("SELECT * FROM engram_nodes WHERE properties LIKE '%' || :keyword || '%'")
        suspend fun searchNodes(keyword: String): List<EngramNode>

        @Query("""
            SELECT n.* FROM engram_nodes n
            INNER JOIN engram_edges e ON n.id = e.toId
            WHERE e.fromId = :nodeId AND e.relation = :relation
        """)
        suspend fun getRelated(nodeId: Long, relation: String): List<EngramNode>

        @Query("SELECT * FROM engram_nodes ORDER BY updatedAt DESC LIMIT :limit")
        suspend fun getRecent(limit: Int): List<EngramNode>

        @Query("SELECT COUNT(*) FROM engram_nodes")
        suspend fun nodeCount(): Int

        @Query("SELECT COUNT(*) FROM engram_edges")
        suspend fun edgeCount(): Int
    }

    @Database(
        entities = [EngramNode::class, EngramEdge::class],
        version = 1,
        exportSchema = false
    )
    abstract class EngramDatabase : RoomDatabase() {
        abstract fun dao(): EngramDao
    }

    private lateinit var db: EngramDatabase
    private lateinit var dao: EngramDao

    fun init(context: Context) {
        db = Room.databaseBuilder(context, EngramDatabase::class.java, "engram.db")
            .fallbackToDestructiveMigration()
            .build()
        dao = db.dao()
        Log.i(TAG, "EngramMemory online.")
    }

    /** Add a knowledge node with typed label and properties map */
    fun addNode(label: String, properties: Map<String, String>): Long {
        var nodeId = 0L
        kotlinx.coroutines.runBlocking(Dispatchers.IO) {
            nodeId = dao.insertNode(
                EngramNode(
                    label = label,
                    properties = com.google.gson.Gson().toJson(properties)
                )
            )
        }
        Log.d(TAG, "Node added [$label] id=$nodeId")
        return nodeId
    }

    /** Link two nodes with a typed relationship */
    suspend fun addEdge(fromId: Long, toId: Long, relation: String, weight: Float = 1.0f) =
        withContext(Dispatchers.IO) {
            dao.insertEdge(EngramEdge(fromId = fromId, toId = toId, relation = relation, weight = weight))
        }

    suspend fun search(keyword: String): List<EngramNode> =
        withContext(Dispatchers.IO) { dao.searchNodes(keyword) }

    suspend fun getByLabel(label: String): List<EngramNode> =
        withContext(Dispatchers.IO) { dao.getNodesByLabel(label) }

    suspend fun getRelated(nodeId: Long, relation: String): List<EngramNode> =
        withContext(Dispatchers.IO) { dao.getRelated(nodeId, relation) }

    suspend fun getRecent(limit: Int = 10): List<EngramNode> =
        withContext(Dispatchers.IO) { dao.getRecent(limit) }

    suspend fun stats(): String = withContext(Dispatchers.IO) {
        "Engram: ${dao.nodeCount()} nodes, ${dao.edgeCount()} edges"
    }

    /** Store Architect's strategic plan (War Time plan, etc.) */
    fun storeStrategicPlan(planName: String, content: String): Long {
        return addNode(
            label = "StrategicPlan",
            properties = mapOf(
                "name" to planName,
                "content" to content,
                "classification" to "SOVEREIGN"
            )
        )
    }

    /** Store trade history entry */
    fun recordTrade(instrument: String, lots: Double, direction: String, result: String): Long {
        return addNode(
            label = "Trade",
            properties = mapOf(
                "instrument" to instrument,
                "lots" to lots.toString(),
                "direction" to direction,
                "result" to result,
                "timestamp" to System.currentTimeMillis().toString()
            )
        )
    }
}
