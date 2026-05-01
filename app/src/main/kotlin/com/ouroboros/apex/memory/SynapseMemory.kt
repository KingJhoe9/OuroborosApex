package com.ouroboros.apex.memory

import android.content.Context
import android.util.Log
import androidx.room.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

/**
 * ╔══════════════════════════════════════════════════════════╗
 * ║  SYNAPSE MEMORY — Short-Term Vector Buffer              ║
 * ║  SQLite + manual cosine similarity for context recall.  ║
 * ║  Rolling window: auto-purges oldest when > 1000 rows.   ║
 * ╚══════════════════════════════════════════════════════════╝
 */
object SynapseMemory {

    private const val TAG = "SynapseMemory"
    private const val MAX_INTERACTIONS = 1000

    @Entity(tableName = "synapse")
    data class Interaction(
        @PrimaryKey(autoGenerate = true) val id: Long = 0,
        val timestamp: Long = System.currentTimeMillis(),
        val inputText: String,
        val responseText: String,
        val ownerConfidence: Float = 1.0f,
        // Vector stored as comma-separated floats (simple TF-IDF approximation)
        val embeddingBlob: String = ""
    )

    @Dao
    interface SynapseDao {
        @Insert
        suspend fun insert(interaction: Interaction): Long

        @Query("SELECT * FROM synapse ORDER BY timestamp DESC LIMIT :limit")
        suspend fun getRecent(limit: Int): List<Interaction>

        @Query("SELECT COUNT(*) FROM synapse")
        suspend fun count(): Int

        @Query("DELETE FROM synapse WHERE id IN (SELECT id FROM synapse ORDER BY timestamp ASC LIMIT :count)")
        suspend fun purgeOldest(count: Int)

        @Query("SELECT * FROM synapse ORDER BY timestamp DESC LIMIT 200")
        suspend fun getAll(): List<Interaction>
    }

    @Database(entities = [Interaction::class], version = 1, exportSchema = false)
    abstract class SynapseDatabase : RoomDatabase() {
        abstract fun dao(): SynapseDao
    }

    private lateinit var db: SynapseDatabase
    private lateinit var dao: SynapseDao

    fun init(context: Context) {
        db = Room.databaseBuilder(context, SynapseDatabase::class.java, "synapse.db")
            .fallbackToDestructiveMigration()
            .build()
        dao = db.dao()
        Log.i(TAG, "SynapseMemory online.")
    }

    suspend fun store(input: String, response: String, ownerConfidence: Float = 1.0f) =
        withContext(Dispatchers.IO) {
            val embedding = vectorise(input)
            dao.insert(Interaction(
                inputText = input,
                responseText = response,
                ownerConfidence = ownerConfidence,
                embeddingBlob = embedding.joinToString(",")
            ))
            // Rolling purge
            val count = dao.count()
            if (count > MAX_INTERACTIONS) {
                dao.purgeOldest(count - MAX_INTERACTIONS)
                Log.d(TAG, "Purged oldest interactions. Buffer at capacity.")
            }
        }

    /** Retrieve top-K most semantically similar past interactions */
    suspend fun retrieveContext(query: String, topK: Int = 5): List<Interaction> =
        withContext(Dispatchers.IO) {
            val queryVec = vectorise(query)
            val all = dao.getAll()
            all.map { interaction ->
                val vec = interaction.embeddingBlob
                    .split(",")
                    .mapNotNull { it.toFloatOrNull() }
                    .toFloatArray()
                val score = if (vec.isNotEmpty()) cosineSimilarity(queryVec, vec) else 0f
                Pair(interaction, score)
            }
                .sortedByDescending { it.second }
                .take(topK)
                .map { it.first }
        }

    suspend fun getRecent(limit: Int = 20): List<Interaction> =
        withContext(Dispatchers.IO) { dao.getRecent(limit) }

    // ── Simple TF-IDF-style bag-of-words vector (128-dim) ─
    private fun vectorise(text: String): FloatArray {
        val vec = FloatArray(128)
        val words = text.lowercase().split(Regex("\\W+")).filter { it.isNotBlank() }
        words.forEach { word ->
            val idx = (word.hashCode() and 0x7FFFFFFF) % 128
            vec[idx] += 1f
        }
        // L2 normalise
        val norm = sqrt(vec.sumOf { (it * it).toDouble() }.toFloat())
        if (norm > 0f) for (i in vec.indices) vec[i] /= norm
        return vec
    }

    private fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        val len = minOf(a.size, b.size)
        var dot = 0f; var normA = 0f; var normB = 0f
        for (i in 0 until len) {
            dot += a[i] * b[i]
            normA += a[i] * a[i]
            normB += b[i] * b[i]
        }
        return if (normA == 0f || normB == 0f) 0f
        else dot / (sqrt(normA) * sqrt(normB))
    }
}
