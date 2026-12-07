package com.meucifra.app.data

import android.content.Context
import android.util.Log
import com.meucifra.app.model.SongChart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class ChartRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    private val writeMutex = Mutex()

    suspend fun loadChart(
        id: String,
        fallbackAsset: String = "sample_chart.json"
    ): SongChart = withContext(Dispatchers.IO) {
        val localFile = chartFile(id)
        if (localFile.exists()) {
            runCatching {
                json.decodeFromString<SongChart>(localFile.readText())
            }.onFailure { error ->
                Log.e(TAG, "Erro ao ler cifra salva ${localFile.name}, usando fallback.", error)
            }.getOrNull()?.let { return@withContext it }
        }

        val rawAsset = context.assets
            .open(fallbackAsset)
            .bufferedReader()
            .use { it.readText() }
        json.decodeFromString<SongChart>(rawAsset)
    }

    suspend fun saveChart(chart: SongChart) = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            runCatching {
                val targetFile = chartFile(chart.id)
                val tempFile = File(context.filesDir, "chart_${chart.id}.json.tmp")
                tempFile.writeText(json.encodeToString(chart))
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
            }.onFailure { error ->
                Log.e(TAG, "Erro ao salvar cifra ${chart.id}.", error)
            }
        }
    }

    private fun chartFile(id: String): File = File(context.filesDir, "chart_$id.json")

    companion object {
        private const val TAG = "ChartRepository"
    }
}
