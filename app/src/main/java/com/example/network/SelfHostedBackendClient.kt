package com.example.network

import android.content.Context
import android.net.Uri
import com.example.model.VideoMetadata
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Streaming
import retrofit2.http.Url
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlin.math.ceil

@JsonClass(generateAdapter = true)
data class ServerHealthResponse(
    val status: String = "ok",
    val gpuAvailable: Boolean = false,
    val gpuName: String = "CPU only",
    val queueLength: Int = 0,
    val modelsReady: List<String> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class InitUploadRequest(
    val fileName: String,
    val fileSizeBytes: Long,
    val totalChunks: Int,
    val durationMs: Long,
)

@JsonClass(generateAdapter = true)
data class InitUploadResponse(
    val uploadId: String,
)

@JsonClass(generateAdapter = true)
data class StartJobRequest(
    val uploadId: String,
    val enableLipSync: Boolean,
    val backgroundVolumePercent: Int,
    val consentConfirmed: Boolean,
)

@JsonClass(generateAdapter = true)
data class JobStatusResponse(
    val jobId: String,
    val status: String, // queued, running, completed, failed, cancelled
    val stageNumber: Int = 1,
    val stageProgressPercent: Int = 0,
    val overallPercent: Int = 0,
    val message: String = "",
    val detectedLanguage: String = "",
    val queuePosition: Int = 0,
    val currentChunk: Int = 0,
    val totalChunks: Int = 0,
    val videoDownloadPath: String? = null,
    val audioDownloadPath: String? = null,
    val srtDownloadPath: String? = null,
    val error: String? = null,
)

interface HindiDubBackendApi {
    @GET("api/health")
    suspend fun healthCheck(): ServerHealthResponse

    @POST("api/uploads/init")
    suspend fun initUpload(@Body request: InitUploadRequest): InitUploadResponse

    @Multipart
    @PUT("api/uploads/{uploadId}/chunk/{chunkIndex}")
    suspend fun uploadChunk(
        @Path("uploadId") uploadId: String,
        @Path("chunkIndex") chunkIndex: Int,
        @Part chunk: MultipartBody.Part,
    )

    @POST("api/uploads/{uploadId}/complete")
    suspend fun completeUpload(@Path("uploadId") uploadId: String)

    @POST("api/jobs")
    suspend fun startJob(@Body request: StartJobRequest): JobStatusResponse

    @GET("api/jobs/{jobId}")
    suspend fun getJobStatus(@Path("jobId") jobId: String): JobStatusResponse

    @DELETE("api/jobs/{jobId}")
    suspend fun cancelJob(@Path("jobId") jobId: String)

    @Streaming
    @GET
    suspend fun downloadFile(@Url fullUrl: String): ResponseBody
}

class SelfHostedBackendClient {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttp: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    private fun normalizeBaseUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim().trimEnd('/')
        require(trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            "Server URL must start with http:// or https://"
        }
        return "$trimmed/"
    }

    private fun apiFor(baseUrl: String): HindiDubBackendApi {
        val normalized = normalizeBaseUrl(baseUrl)
        return Retrofit.Builder()
            .baseUrl(normalized)
            .client(okHttp)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(HindiDubBackendApi::class.java)
    }

    suspend fun checkHealth(baseUrl: String): ServerHealthResponse = withContext(Dispatchers.IO) {
        apiFor(baseUrl).healthCheck()
    }

    suspend fun uploadVideoResumable(
        context: Context,
        baseUrl: String,
        uri: Uri,
        metadata: VideoMetadata,
        onProgress: (percent: Int, detail: String) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val api = apiFor(baseUrl)
        val chunkSize = 4 * 1024 * 1024 // 4 MB chunks for mobile network resilience
        val totalBytes = metadata.fileSizeBytes.coerceAtLeast(1L)
        val totalChunks = ceil(totalBytes.toDouble() / chunkSize.toDouble()).toInt().coerceAtLeast(1)

        val initResp = api.initUpload(
            InitUploadRequest(
                fileName = metadata.displayName,
                fileSizeBytes = metadata.fileSizeBytes,
                totalChunks = totalChunks,
                durationMs = metadata.durationMs,
            ),
        )

        context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(chunkSize)
            var chunkIndex = 0
            var totalUploaded = 0L
            while (true) {
                ensureActive()
                val read = input.read(buf)
                if (read <= 0) break
                val slice = if (read == buf.size) buf else buf.copyOf(read)
                val body = slice.toRequestBody("application/octet-stream".toMediaType())
                val part = MultipartBody.Part.createFormData("file", "chunk_$chunkIndex", body)
                api.uploadChunk(initResp.uploadId, chunkIndex, part)

                totalUploaded += read
                chunkIndex++
                val pct = ((totalUploaded.toDouble() / totalBytes) * 100.0).toInt().coerceIn(0, 99)
                onProgress(pct, "Uploading chunk $chunkIndex/$totalChunks")
            }
        } ?: throw IllegalStateException("Unable to read selected video stream.")

        api.completeUpload(initResp.uploadId)
        onProgress(100, "Upload complete")
        initResp.uploadId
    }

    suspend fun startJob(
        baseUrl: String,
        uploadId: String,
        enableLipSync: Boolean,
        backgroundVolumePercent: Int,
    ): JobStatusResponse = withContext(Dispatchers.IO) {
        apiFor(baseUrl).startJob(
            StartJobRequest(
                uploadId = uploadId,
                enableLipSync = enableLipSync,
                backgroundVolumePercent = backgroundVolumePercent,
                consentConfirmed = true,
            ),
        )
    }

    suspend fun pollJob(baseUrl: String, jobId: String): JobStatusResponse = withContext(Dispatchers.IO) {
        apiFor(baseUrl).getJobStatus(jobId)
    }

    suspend fun cancelJob(baseUrl: String, jobId: String) = withContext(Dispatchers.IO) {
        runCatching { apiFor(baseUrl).cancelJob(jobId) }
    }

    suspend fun downloadArtifact(
        baseUrl: String,
        relativeOrFullPath: String,
        destination: File,
        onProgress: (Int) -> Unit = {},
    ): File = withContext(Dispatchers.IO) {
        val base = normalizeBaseUrl(baseUrl).trimEnd('/')
        val url = if (relativeOrFullPath.startsWith("http://") || relativeOrFullPath.startsWith("https://")) {
            relativeOrFullPath
        } else {
            val path = if (relativeOrFullPath.startsWith("/")) relativeOrFullPath else "/$relativeOrFullPath"
            "$base$path"
        }

        val request = Request.Builder().url(url).build()
        okHttp.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Download failed with HTTP ${response.code}")
            }
            val body = response.body ?: throw IllegalStateException("Empty download body")
            val total = body.contentLength().coerceAtLeast(1L)
            val buf = ByteArray(64 * 1024)
            var downloaded = 0L
            body.byteStream().use { input ->
                FileOutputStream(destination).use { out ->
                    while (true) {
                        ensureActive()
                        val read = input.read(buf)
                        if (read <= 0) break
                        out.write(buf, 0, read)
                        downloaded += read
                        val pct = ((downloaded.toDouble() / total) * 100.0).toInt().coerceIn(0, 99)
                        onProgress(pct)
                    }
                }
            }
        }
        onProgress(100)
        destination
    }
}
