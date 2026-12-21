package com.nitroapex.racing3d.data

import android.content.Context
import android.content.SharedPreferences
import com.nitroapex.racing3d.core.CarCustomization
import com.nitroapex.racing3d.core.CarUpgradeState
import com.nitroapex.racing3d.core.ConnectionMode
import com.nitroapex.racing3d.core.ControlMode
import com.nitroapex.racing3d.core.CosmeticCatalog
import com.nitroapex.racing3d.core.DiffuserStyle
import com.nitroapex.racing3d.core.GhostFrame
import com.nitroapex.racing3d.core.GraphicsQuality
import com.nitroapex.racing3d.core.LightKitStyle
import com.nitroapex.racing3d.core.PlayerProfile
import com.nitroapex.racing3d.core.RaceMode
import com.nitroapex.racing3d.core.SupercarCatalog
import com.nitroapex.racing3d.core.SupercarId
import com.nitroapex.racing3d.core.TrackId
import com.nitroapex.racing3d.core.WheelStyle
import com.nitroapex.racing3d.security.SecurityVault
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Pure-Kotlin JSON serialization helpers for [PlayerProfile] and [GhostFrame] lists.
 */
fun profileToJson(profile: PlayerProfile): String = ProfileRepository.profileToJson(profile)

fun profileFromJson(json: String): PlayerProfile = ProfileRepository.profileFromJson(json)

fun ghostToJson(frames: List<GhostFrame>): String = ProfileRepository.ghostToJson(frames)

fun ghostFromJson(json: String): List<GhostFrame> = ProfileRepository.ghostFromJson(json)

/**
 * Persistent local storage for [PlayerProfile] (via [SharedPreferences]) and
 * per-track offline ghost recordings (via JSON files in `filesDir/ghosts/`).
 */
class ProfileRepository(context: Context) {

    private val appContext: Context = context.applicationContext ?: context
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val vault = SecurityVault(appContext)

    private val profileLock = Any()
    private val ghostLock = Any()

    private fun ghostsDir(): File = File(appContext.filesDir, GHOSTS_DIR_NAME).apply {
        if (!exists()) mkdirs()
    }

    private fun ghostFile(trackId: TrackId): File =
        File(ghostsDir(), "${trackId.name.lowercase()}.json")

    fun loadProfile(): PlayerProfile {
        synchronized(profileLock) {
            val raw = prefs.getString(KEY_PROFILE_JSON, null)
            if (raw.isNullOrBlank()) {
                val created = defaultProfile()
                prefs.edit().putString(KEY_PROFILE_JSON, vault.encrypt(profileToJson(created))).apply()
                return created
            }
            return try {
                val decryptedJson = vault.decryptOrMigrate(raw)
                if (decryptedJson == null) {
                    val reset = defaultProfile()
                    prefs.edit().putString(KEY_PROFILE_JSON, vault.encrypt(profileToJson(reset))).apply()
                    return reset
                }
                val parsed = profileFromJson(decryptedJson)
                val sanitized = SecurityVault.sanitizeProfileInvariants(parsed)
                val fixed = if (sanitized.playerId.isBlank()) {
                    sanitized.copy(playerId = UUID.randomUUID().toString())
                } else {
                    sanitized
                }
                // Upgrade legacy plaintext v1 JSON or fixed IDs into AEAD v2 ciphertext
                if (!vault.isEncryptedPayload(raw) || fixed != parsed) {
                    prefs.edit().putString(KEY_PROFILE_JSON, vault.encrypt(profileToJson(fixed))).apply()
                }
                fixed
            } catch (_: Throwable) {
                val fallback = defaultProfile()
                prefs.edit().putString(KEY_PROFILE_JSON, vault.encrypt(profileToJson(fallback))).apply()
                fallback
            }
        }
    }

    fun saveProfile(profile: PlayerProfile) {
        synchronized(profileLock) {
            val sanitized = SecurityVault.sanitizeProfileInvariants(profile)
            prefs.edit().putString(KEY_PROFILE_JSON, vault.encrypt(profileToJson(sanitized))).apply()
        }
    }

    fun saveGhost(trackId: TrackId, frames: List<GhostFrame>) {
        synchronized(ghostLock) {
            val dir = ghostsDir()
            val target = ghostFile(trackId)
            val tmp = File(dir, "${trackId.name.lowercase()}.json.tmp")
            val json = ghostToJson(frames)
            try {
                tmp.writeText(json, Charsets.UTF_8)
                if (target.exists() && !target.delete()) {
                    target.writeText(json, Charsets.UTF_8)
                    tmp.delete()
                } else if (!tmp.renameTo(target)) {
                    target.writeText(json, Charsets.UTF_8)
                    tmp.delete()
                }
            } catch (_: Throwable) {
                try {
                    tmp.delete()
                } catch (_: Throwable) {
                }
            }
        }
    }

    fun loadGhost(trackId: TrackId): List<GhostFrame> {
        synchronized(ghostLock) {
            val file = ghostFile(trackId)
            if (!file.exists() || !file.isFile) return emptyList()
            return try {
                val text = file.readText(Charsets.UTF_8)
                if (text.isBlank()) emptyList() else ghostFromJson(text)
            } catch (_: Throwable) {
                emptyList()
            }
        }
    }

    companion object {
        private const val PREFS_NAME = "nitro_apex_profile_prefs"
        private const val KEY_PROFILE_JSON = "player_profile_json"
        private const val GHOSTS_DIR_NAME = "ghosts"

        const val DEFAULT_BADGE = "APEX"
        const val STARTER_CREDITS = 60_000
        const val DEFAULT_SERVER_URL = "http://10.0.2.2:8080"

        fun defaultProfile(playerId: String = UUID.randomUUID().toString()): PlayerProfile {
            val defaultUpgrades = SupercarCatalog.allCars.associate { it.id to CarUpgradeState() }
            val defaultCustomizations = SupercarCatalog.allCars.associate {
                it.id to CarCustomization(
                    paintArgb = it.defaultPaintArgb,
                    underglowArgb = it.defaultUnderglowArgb
                )
            }
            return PlayerProfile(
                playerId = playerId,
                badge = DEFAULT_BADGE,
                credits = STARTER_CREDITS,
                selectedCarId = SupercarId.NISSAN_GTR_NISMO,
                selectedTrackId = TrackId.TOKYO_NEON,
                selectedRaceMode = RaceMode.CLASSIC,
                unlockedCars = SupercarCatalog.starterUnlocked,
                upgrades = defaultUpgrades,
                customizations = defaultCustomizations,
                bestTimesMs = emptyMap(),
                trackStars = emptyMap(),
                controlMode = ControlMode.TOUCH_STEER,
                autoAccel = true,
                tiltSensitivity = 1.0f,
                soundEnabled = true,
                graphicsQuality = GraphicsQuality.HIGH,
                connectionMode = ConnectionMode.OFFLINE,
                serverUrl = DEFAULT_SERVER_URL
            )
        }

        fun profileToJson(profile: PlayerProfile): String {
            val root = JSONObject()
            root.put("playerId", profile.playerId)
            root.put("badge", profile.badge)
            root.put("credits", profile.credits)
            root.put("selectedCarId", profile.selectedCarId.name)
            root.put("selectedTrackId", profile.selectedTrackId.name)
            root.put("selectedRaceMode", profile.selectedRaceMode.name)

            val unlockedArr = JSONArray()
            for (carId in profile.unlockedCars) {
                unlockedArr.put(carId.name)
            }
            root.put("unlockedCars", unlockedArr)

            val upgradesObj = JSONObject()
            for ((carId, up) in profile.upgrades) {
                val uo = JSONObject()
                uo.put("speedLevel", up.speedLevel)
                uo.put("accelLevel", up.accelLevel)
                uo.put("handlingLevel", up.handlingLevel)
                uo.put("nitroLevel", up.nitroLevel)
                upgradesObj.put(carId.name, uo)
            }
            root.put("upgrades", upgradesObj)

            val custObj = JSONObject()
            for ((carId, cust) in profile.customizations) {
                val co = JSONObject()
                co.put("paintArgb", cust.paintArgb)
                co.put("underglowArgb", cust.underglowArgb)
                co.put("wheelStyle", cust.wheelStyle.name)
                co.put("diffuserStyle", cust.diffuserStyle.name)
                co.put("lightKitStyle", cust.lightKitStyle.name)
                custObj.put(carId.name, co)
            }
            root.put("customizations", custObj)

            val bestObj = JSONObject()
            for ((trackId, timeMs) in profile.bestTimesMs) {
                bestObj.put(trackId.name, timeMs)
            }
            root.put("bestTimesMs", bestObj)

            val starsObj = JSONObject()
            for ((trackId, stars) in profile.trackStars) {
                starsObj.put(trackId.name, stars)
            }
            root.put("trackStars", starsObj)

            val cosmeticsArr = JSONArray()
            for (itemId in profile.unlockedCosmetics) {
                cosmeticsArr.put(itemId)
            }
            root.put("unlockedCosmetics", cosmeticsArr)
            root.put("completedMissions", profile.completedMissions)
            root.put("adsWatchedCount", profile.adsWatchedCount)

            root.put("controlMode", profile.controlMode.name)
            root.put("autoAccel", profile.autoAccel)
            root.put("tiltSensitivity", safeFloat(profile.tiltSensitivity).toDouble())
            root.put("soundEnabled", profile.soundEnabled)
            root.put("graphicsQuality", profile.graphicsQuality.name)
            root.put("connectionMode", profile.connectionMode.name)
            root.put("serverUrl", profile.serverUrl)
            return root.toString()
        }

        fun profileFromJson(json: String): PlayerProfile {
            val root = JSONObject(json)

            val playerId = root.optString("playerId", "").ifBlank { UUID.randomUUID().toString() }
            val badge = root.optString("badge", DEFAULT_BADGE).ifBlank { DEFAULT_BADGE }
            val credits = root.optInt("credits", STARTER_CREDITS)

            val selectedCarId = enumOrDefault(
                root.optString("selectedCarId", ""),
                SupercarId.NISSAN_GTR_NISMO
            )
            val selectedTrackId = enumOrDefault(
                root.optString("selectedTrackId", ""),
                TrackId.TOKYO_NEON
            )
            val selectedRaceMode = enumOrDefault(
                root.optString("selectedRaceMode", ""),
                RaceMode.CLASSIC
            )

            val unlockedCars = if (root.has("unlockedCars")) {
                val arr = root.optJSONArray("unlockedCars")
                val set = LinkedHashSet<SupercarId>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        enumOrNull<SupercarId>(arr.optString(i, ""))?.let { set.add(it) }
                    }
                }
                set
            } else {
                SupercarCatalog.starterUnlocked
            }

            val upgrades = if (root.has("upgrades")) {
                val map = LinkedHashMap<SupercarId, CarUpgradeState>()
                val upgradesObj = root.optJSONObject("upgrades")
                if (upgradesObj != null) {
                    val keys = upgradesObj.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val carId = enumOrNull<SupercarId>(key) ?: continue
                        val uo = upgradesObj.optJSONObject(key) ?: continue
                        map[carId] = CarUpgradeState(
                            speedLevel = uo.optInt("speedLevel", 0),
                            accelLevel = uo.optInt("accelLevel", 0),
                            handlingLevel = uo.optInt("handlingLevel", 0),
                            nitroLevel = uo.optInt("nitroLevel", 0)
                        )
                    }
                }
                map
            } else {
                SupercarCatalog.allCars.associate { it.id to CarUpgradeState() }
            }

            val customizations = if (root.has("customizations")) {
                val map = LinkedHashMap<SupercarId, CarCustomization>()
                val custObj = root.optJSONObject("customizations")
                if (custObj != null) {
                    val keys = custObj.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val carId = enumOrNull<SupercarId>(key) ?: continue
                        val co = custObj.optJSONObject(key) ?: continue
                        val spec = SupercarCatalog.get(carId)
                        map[carId] = CarCustomization(
                            paintArgb = co.optInt("paintArgb", spec.defaultPaintArgb),
                            underglowArgb = co.optInt("underglowArgb", spec.defaultUnderglowArgb),
                            wheelStyle = enumOrDefault(co.optString("wheelStyle", ""), WheelStyle.TWIN_5_SPOKE),
                            diffuserStyle = enumOrDefault(co.optString("diffuserStyle", ""), DiffuserStyle.STOCK_AERO),
                            lightKitStyle = enumOrDefault(co.optString("lightKitStyle", ""), LightKitStyle.XENON_WHITE)
                        )
                    }
                }
                map
            } else {
                SupercarCatalog.allCars.associate {
                    it.id to CarCustomization(it.defaultPaintArgb, it.defaultUnderglowArgb)
                }
            }

            val bestTimesMs = LinkedHashMap<TrackId, Long>()
            val bestObj = root.optJSONObject("bestTimesMs")
            if (bestObj != null) {
                val keys = bestObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val trackId = enumOrNull<TrackId>(key) ?: continue
                    bestTimesMs[trackId] = bestObj.optLong(key, 0L)
                }
            }

            val trackStars = LinkedHashMap<TrackId, Int>()
            val starsObj = root.optJSONObject("trackStars")
            if (starsObj != null) {
                val keys = starsObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val trackId = enumOrNull<TrackId>(key) ?: continue
                    trackStars[trackId] = starsObj.optInt(key, 0)
                }
            }

            val controlMode = enumOrDefault(
                root.optString("controlMode", ""),
                ControlMode.TOUCH_STEER
            )
            val autoAccel = root.optBoolean("autoAccel", true)
            val tiltSensitivity = safeFloat(root.optDouble("tiltSensitivity", 1.0).toFloat())
                .let { if (it <= 0f) 1.0f else it }
            val soundEnabled = root.optBoolean("soundEnabled", true)
            val graphicsQuality = enumOrDefault(
                root.optString("graphicsQuality", ""),
                GraphicsQuality.HIGH
            )
            val connectionMode = enumOrDefault(
                root.optString("connectionMode", ""),
                ConnectionMode.OFFLINE
            )
            val serverUrl = root.optString("serverUrl", DEFAULT_SERVER_URL)
                .ifBlank { DEFAULT_SERVER_URL }

            val unlockedCosmetics = if (root.has("unlockedCosmetics")) {
                val arr = root.optJSONArray("unlockedCosmetics")
                val set = LinkedHashSet<String>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val itemId = arr.optString(i, "").trim()
                        if (itemId.isNotEmpty()) set.add(itemId)
                    }
                }
                set
            } else {
                CosmeticCatalog.defaultUnlockedIds
            }
            val completedMissions = root.optInt("completedMissions", 0).coerceAtLeast(0)
            val adsWatchedCount = root.optInt("adsWatchedCount", 0).coerceAtLeast(0)

            return PlayerProfile(
                playerId = playerId,
                badge = badge,
                credits = credits,
                selectedCarId = selectedCarId,
                selectedTrackId = selectedTrackId,
                selectedRaceMode = selectedRaceMode,
                unlockedCars = unlockedCars,
                upgrades = upgrades,
                customizations = customizations,
                bestTimesMs = bestTimesMs,
                trackStars = trackStars,
                controlMode = controlMode,
                autoAccel = autoAccel,
                tiltSensitivity = tiltSensitivity,
                soundEnabled = soundEnabled,
                graphicsQuality = graphicsQuality,
                connectionMode = connectionMode,
                serverUrl = serverUrl,
                unlockedCosmetics = unlockedCosmetics,
                completedMissions = completedMissions,
                adsWatchedCount = adsWatchedCount
            )
        }

        fun ghostToJson(frames: List<GhostFrame>): String {
            val root = JSONObject()
            val arr = JSONArray()
            for (f in frames) {
                val row = JSONArray()
                row.put(f.timeMs)
                row.put(safeFloat(f.x).toDouble())
                row.put(safeFloat(f.y).toDouble())
                row.put(safeFloat(f.z).toDouble())
                row.put(safeFloat(f.fx).toDouble())
                row.put(safeFloat(f.fy).toDouble())
                row.put(safeFloat(f.fz).toDouble())
                row.put(safeFloat(f.ux).toDouble())
                row.put(safeFloat(f.uy).toDouble())
                row.put(safeFloat(f.uz).toDouble())
                arr.put(row)
            }
            root.put("frames", arr)
            return root.toString()
        }

        fun ghostFromJson(json: String): List<GhostFrame> {
            val trimmed = json.trim()
            if (trimmed.isEmpty()) return emptyList()

            val arr: JSONArray = if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                JSONObject(trimmed).optJSONArray("frames") ?: return emptyList()
            }

            val result = ArrayList<GhostFrame>(arr.length())
            for (i in 0 until arr.length()) {
                val rowArr = arr.optJSONArray(i)
                if (rowArr != null && rowArr.length() >= 10) {
                    result.add(
                        GhostFrame(
                            timeMs = rowArr.optLong(0, 0L),
                            x = safeFloat(rowArr.optDouble(1, 0.0).toFloat()),
                            y = safeFloat(rowArr.optDouble(2, 0.0).toFloat()),
                            z = safeFloat(rowArr.optDouble(3, 0.0).toFloat()),
                            fx = safeFloat(rowArr.optDouble(4, 0.0).toFloat()),
                            fy = safeFloat(rowArr.optDouble(5, 0.0).toFloat()),
                            fz = safeFloat(rowArr.optDouble(6, -1.0).toFloat()),
                            ux = safeFloat(rowArr.optDouble(7, 0.0).toFloat()),
                            uy = safeFloat(rowArr.optDouble(8, 1.0).toFloat()),
                            uz = safeFloat(rowArr.optDouble(9, 0.0).toFloat())
                        )
                    )
                } else {
                    val obj = arr.optJSONObject(i) ?: continue
                    result.add(
                        GhostFrame(
                            timeMs = obj.optLong("timeMs", 0L),
                            x = safeFloat(obj.optDouble("x", 0.0).toFloat()),
                            y = safeFloat(obj.optDouble("y", 0.0).toFloat()),
                            z = safeFloat(obj.optDouble("z", 0.0).toFloat()),
                            fx = safeFloat(obj.optDouble("fx", 0.0).toFloat()),
                            fy = safeFloat(obj.optDouble("fy", 0.0).toFloat()),
                            fz = safeFloat(obj.optDouble("fz", -1.0).toFloat()),
                            ux = safeFloat(obj.optDouble("ux", 0.0).toFloat()),
                            uy = safeFloat(obj.optDouble("uy", 1.0).toFloat()),
                            uz = safeFloat(obj.optDouble("uz", 0.0).toFloat())
                        )
                    )
                }
            }
            return result
        }

        private fun safeFloat(v: Float): Float {
            if (!v.isFinite()) return 0f
            return if (v == 0f) 0f else v
        }

        private inline fun <reified T : Enum<T>> enumOrNull(name: String): T? {
            if (name.isBlank()) return null
            return try {
                enumValueOf<T>(name)
            } catch (_: IllegalArgumentException) {
                null
            }
        }

        private inline fun <reified T : Enum<T>> enumOrDefault(name: String, default: T): T =
            enumOrNull<T>(name) ?: default
    }
}
