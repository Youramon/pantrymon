package com.youramon.pantryramon.integration

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.youramon.pantryramon.model.BodyMetricsSnapshot
import com.youramon.pantryramon.model.DailyNutritionSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

enum class HealthConnectAvailability {
    AVAILABLE,
    UPDATE_REQUIRED,
    UNAVAILABLE
}

data class HealthConnectUiState(
    val availability: HealthConnectAvailability = HealthConnectAvailability.UNAVAILABLE,
    val hasNutritionRead: Boolean = false,
    val hasWeightRead: Boolean = false,
    val hasBodyFatRead: Boolean = false,
    val loading: Boolean = false,
    val todaySummary: DailyNutritionSummary = DailyNutritionSummary(),
    val bodyMetrics: BodyMetricsSnapshot = BodyMetricsSnapshot(),
    val lastSyncedEpochMs: Long? = null,
    val errorMessage: String? = null
) {
    val isConnected: Boolean
        get() = hasNutritionRead || hasWeightRead || hasBodyFatRead
}

data class RawNutritionSample(
    val name: String? = null,
    val calories: Double? = null,
    val proteinGrams: Double? = null,
    val carbsGrams: Double? = null,
    val fatGrams: Double? = null,
    val fiberGrams: Double? = null,
    val sugarGrams: Double? = null,
    val saturatedFatGrams: Double? = null,
    val sodiumMg: Double? = null,
    val potassiumMg: Double? = null,
    val calciumMg: Double? = null,
    val ironMg: Double? = null,
    val magnesiumMg: Double? = null,
    val zincMg: Double? = null,
    val vitaminAMcg: Double? = null,
    val vitaminCMg: Double? = null,
    val vitaminDMcg: Double? = null,
    val vitaminEMg: Double? = null,
    val vitaminKMcg: Double? = null,
    val vitaminB12Mcg: Double? = null,
    val folateMcg: Double? = null
)

class HealthConnectManager(private val context: Context) {

    private val nutritionRead = HealthPermission.getReadPermission(NutritionRecord::class)
    private val weightRead = HealthPermission.getReadPermission(WeightRecord::class)
    private val bodyFatRead = HealthPermission.getReadPermission(BodyFatRecord::class)
    private val historyRead = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY

    val corePermissions: Set<String> = setOf(nutritionRead, weightRead, bodyFatRead)
    val connectPermissions: Set<String> = corePermissions + historyRead

    private val client: HealthConnectClient? by lazy {
        runCatching { HealthConnectClient.getOrCreate(context) }.getOrNull()
    }

    private val _state = MutableStateFlow(HealthConnectUiState())
    val state: StateFlow<HealthConnectUiState> = _state.asStateFlow()

    fun permissionRequestContract() = PermissionController.createRequestPermissionResultContract()

    fun availability(): HealthConnectAvailability {
        val sdkStatus = HealthConnectClient.getSdkStatus(context, PROVIDER_PACKAGE)
        return when (sdkStatus) {
            HealthConnectClient.SDK_AVAILABLE -> HealthConnectAvailability.AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthConnectAvailability.UPDATE_REQUIRED
            else -> HealthConnectAvailability.UNAVAILABLE
        }
    }

    fun managePermissionsIntent(): Intent {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Intent("android.health.connect.action.MANAGE_HEALTH_PERMISSIONS")
                .putExtra(Intent.EXTRA_PACKAGE_NAME, context.packageName)
        } else {
            Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
        }
        return intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun playStoreIntent(): Intent = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("market://details?id=$PROVIDER_PACKAGE")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    suspend fun refresh(zoneId: ZoneId = ZoneId.systemDefault()): HealthConnectUiState {
        val avail = availability()
        if (avail != HealthConnectAvailability.AVAILABLE) {
            val updated = HealthConnectUiState(availability = avail)
            _state.value = updated
            return updated
        }

        val c = client ?: run {
            val updated = HealthConnectUiState(availability = HealthConnectAvailability.UNAVAILABLE)
            _state.value = updated
            return updated
        }

        _state.value = _state.value.copy(availability = avail, loading = true, errorMessage = null)

        return try {
            val granted = c.permissionController.getGrantedPermissions()
            val hasNutr = nutritionRead in granted
            val hasWeight = weightRead in granted
            val hasBf = bodyFatRead in granted

            val todaySummary = if (hasNutr) {
                readTodayNutritionSummary(c, zoneId)
            } else {
                DailyNutritionSummary(dateIso = LocalDate.now(zoneId).toString())
            }

            val metrics = readLatestBodyMetrics(c, hasWeight, hasBf)

            val next = HealthConnectUiState(
                availability = avail,
                hasNutritionRead = hasNutr,
                hasWeightRead = hasWeight,
                hasBodyFatRead = hasBf,
                loading = false,
                todaySummary = todaySummary,
                bodyMetrics = metrics,
                lastSyncedEpochMs = System.currentTimeMillis(),
                errorMessage = null
            )
            _state.value = next
            next
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Health Connect refresh failed: ${e.javaClass.simpleName}", e)
            val err = _state.value.copy(
                availability = avail,
                loading = false,
                errorMessage = e.localizedMessage ?: e.javaClass.simpleName
            )
            _state.value = err
            err
        }
    }

    private suspend fun readTodayNutritionSummary(
        c: HealthConnectClient,
        zoneId: ZoneId
    ): DailyNutritionSummary {
        val today = LocalDate.now(zoneId)
        val start = today.atStartOfDay(zoneId).toInstant()
        val end = Instant.now().coerceAtLeast(start.plusSeconds(1))
        val records = readAllPages { pageToken ->
            val resp = c.readRecords(
                ReadRecordsRequest(
                    recordType = NutritionRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(start, end),
                    pageToken = pageToken
                )
            )
            resp.records to resp.pageToken
        }
        val samples = records.map { rec ->
            RawNutritionSample(
                name = rec.name,
                calories = rec.energy?.inKilocalories,
                proteinGrams = rec.protein?.inGrams,
                carbsGrams = rec.totalCarbohydrate?.inGrams,
                fatGrams = rec.totalFat?.inGrams,
                fiberGrams = rec.dietaryFiber?.inGrams,
                sugarGrams = rec.sugar?.inGrams,
                saturatedFatGrams = rec.saturatedFat?.inGrams,
                sodiumMg = rec.sodium?.inMilligrams,
                potassiumMg = rec.potassium?.inMilligrams,
                calciumMg = rec.calcium?.inMilligrams,
                ironMg = rec.iron?.inMilligrams,
                magnesiumMg = rec.magnesium?.inMilligrams,
                zincMg = rec.zinc?.inMilligrams,
                vitaminAMcg = rec.vitaminA?.inMicrograms,
                vitaminCMg = rec.vitaminC?.inMilligrams,
                vitaminDMcg = rec.vitaminD?.inMicrograms,
                vitaminEMg = rec.vitaminE?.inMilligrams,
                vitaminKMcg = rec.vitaminK?.inMicrograms,
                vitaminB12Mcg = rec.vitaminB12?.inMicrograms,
                folateMcg = rec.folate?.inMicrograms
            )
        }
        return aggregateNutritionSamples(dateIso = today.toString(), samples = samples)
    }

    private suspend fun readLatestBodyMetrics(
        c: HealthConnectClient,
        hasWeight: Boolean,
        hasBodyFat: Boolean
    ): BodyMetricsSnapshot {
        val now = Instant.now()
        val from = now.minus(365, ChronoUnit.DAYS)
        val latestWeight = if (hasWeight) {
            runCatching {
                readAllPages { pageToken ->
                    val resp = c.readRecords(
                        ReadRecordsRequest(
                            recordType = WeightRecord::class,
                            timeRangeFilter = TimeRangeFilter.between(from, now),
                            pageToken = pageToken
                        )
                    )
                    resp.records to resp.pageToken
                }.maxByOrNull { it.time }
            }.getOrNull()
        } else null

        val latestBf = if (hasBodyFat) {
            runCatching {
                readAllPages { pageToken ->
                    val resp = c.readRecords(
                        ReadRecordsRequest(
                            recordType = BodyFatRecord::class,
                            timeRangeFilter = TimeRangeFilter.between(from, now),
                            pageToken = pageToken
                        )
                    )
                    resp.records to resp.pageToken
                }.maxByOrNull { it.time }
            }.getOrNull()
        } else null

        return BodyMetricsSnapshot(
            weightKg = latestWeight?.weight?.inKilograms?.takeIf { it.isFinite() && it > 20.0 },
            weightRecordedAtEpochMs = latestWeight?.time?.toEpochMilli(),
            bodyFatFraction = latestBf?.percentage?.value?.let { pct ->
                (pct / 100.0).takeIf { it.isFinite() && it in 0.02..0.70 }
            },
            bodyFatRecordedAtEpochMs = latestBf?.time?.toEpochMilli()
        )
    }

    private suspend fun <T> readAllPages(
        fetchPage: suspend (pageToken: String?) -> Pair<List<T>, String?>
    ): List<T> {
        val all = mutableListOf<T>()
        var token: String? = null
        var guard = 0
        do {
            val (items, nextToken) = fetchPage(token)
            all += items
            token = nextToken
            guard++
        } while (token != null && guard < 50)
        return all
    }

    companion object {
        private const val TAG = "PantryRamonHC"
        private const val PROVIDER_PACKAGE = "com.google.android.apps.healthdata"

        fun aggregateNutritionSamples(
            dateIso: String,
            samples: List<RawNutritionSample>
        ): DailyNutritionSummary {
            fun sum(selector: (RawNutritionSample) -> Double?): Double =
                samples.sumOf { selector(it)?.takeIf { v -> v.isFinite() && v >= 0.0 } ?: 0.0 }

            return DailyNutritionSummary(
                dateIso = dateIso,
                mealCount = samples.size,
                mealNames = samples.mapNotNull { it.name?.trim()?.takeIf(String::isNotEmpty) },
                calories = sum { it.calories },
                protein = sum { it.proteinGrams },
                carbs = sum { it.carbsGrams },
                fat = sum { it.fatGrams },
                fiber = sum { it.fiberGrams },
                sugar = sum { it.sugarGrams },
                saturatedFat = sum { it.saturatedFatGrams },
                sodiumMg = sum { it.sodiumMg },
                potassiumMg = sum { it.potassiumMg },
                calciumMg = sum { it.calciumMg },
                ironMg = sum { it.ironMg },
                magnesiumMg = sum { it.magnesiumMg },
                zincMg = sum { it.zincMg },
                vitaminAMcg = sum { it.vitaminAMcg },
                vitaminCMg = sum { it.vitaminCMg },
                vitaminDMcg = sum { it.vitaminDMcg },
                vitaminEMg = sum { it.vitaminEMg },
                vitaminKMcg = sum { it.vitaminKMcg },
                vitaminB12Mcg = sum { it.vitaminB12Mcg },
                folateMcg = sum { it.folateMcg }
            )
        }
    }
}
