package com.personalaios.app.data.profile

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Typed mirror of /context/operating_profile.json (snake_case keys mapped by the Json naming strategy). */
@Serializable
data class OperatingProfile(
    val userProfile: UserProfile = UserProfile(),
    val prayerAnchors: PrayerAnchors = PrayerAnchors(),
    val loadSheddingPkt: LoadShedding = LoadShedding(),
    val fixedCommitments: FixedCommitments = FixedCommitments(),
    val dailyMandatoryQuotas: DailyQuotas = DailyQuotas(),
    val weekendDeepTracks: WeekendTracks = WeekendTracks(),
    val antiDistractionRules: AntiDistractionRules = AntiDistractionRules(),
)

@Serializable
data class UserProfile(
    val location: String = "",
    val timezone: String = "Asia/Karachi",
    val device: String = "",
    val sleepTargetPkt: String = "23:30",
    val sleepHardCutoffPkt: String = "00:00",
    val wakeTimePkt: String = "04:30",
    val middayNapMinutes: Int = 55,
)

@Serializable
data class PrayerAnchors(
    val jamaatDefaultsWinterPkt: JamaatDefaults = JamaatDefaults(),
    val silentBufferBeforeMin: Int = 10,
    val silentBufferAfterMin: Int = 15,
)

@Serializable
data class JamaatDefaults(
    val fajr: String = "06:35",
    val zuhrUniMonThu: String = "13:30",
    val zuhrHomeFriSun: String = "14:00",
    val asr: String = "16:30",
    val maghrib: String = "17:40",
    val isha: String = "19:30",
)

@Serializable
data class OffWindow(val start: String = "", val end: String = "", val hours: Int = 0)

@Serializable
data class LoadShedding(
    val standardOffWindows: List<OffWindow> = emptyList(),
    val fridayEveningOverrideOff: List<OffWindow> = emptyList(),
    val criticalChargeAlertsPkt: List<String> = listOf("15:45"),
    val backupHardware: BackupHardware = BackupHardware(),
)

@Serializable
data class BackupHardware(
    val laptopBattery: Boolean = true,
    val backupWifi: Boolean = true,
    val lateEveningDrainRiskAfterPkt: String = "21:30",
)

@Serializable
data class FixedCommitments(
    val university: Commitment = Commitment(),
    val tuition: Commitment = Commitment(),
)

@Serializable
data class Commitment(
    val days: List<String> = emptyList(),
    val windowPkt: String = "",
)

@Serializable
data class DailyQuotas(
    val snapLenses: SnapQuota = SnapQuota(),
    val emailOutreach: EmailQuota = EmailQuota(),
    val dmOutreach: DmQuota = DmQuota(),
    val personalBranding: BrandingQuota = BrandingQuota(),
)

@Serializable
data class SnapQuota(
    val target: Int = 20,
    val accounts: Int = 2,
    val primaryPublishWindowPkt: String = "05:00-06:25",
    val holidayOverflowPkt: String = "07:00-07:45",
    val projectCreationWindowPkt: String = "21:55-23:15",
)

@Serializable
data class EmailQuota(
    val target: Int = 60,
    val triggerWindowPkt: String = "04:45-07:20",
)

@Serializable
data class DmQuota(
    val targetMin: Int = 15,
    val targetMax: Int = 20,
    val primaryWindowPkt: String = "20:00-21:30",
)

@Serializable
data class BrandingQuota(
    val target: Int = 1,
    val platforms: List<String> = listOf("LinkedIn", "Facebook", "Instagram", "Threads"),
    val primaryWindowPkt: String = "18:35-19:20",
)

@Serializable
data class WeekendTracks(
    val days: List<String> = emptyList(),
    val mvpBuild: Track = Track(),
    val agenticAiCourse: Track = Track(),
)

@Serializable
data class Track(
    val days: List<String> = emptyList(),
    val primaryWindowPkt: String = "08:30-11:30",
)

@Serializable
data class AntiDistractionRules(
    val defaultLockMode: String = "hybrid",
    val softFrictionAllDay: Boolean = true,
    val hardLockDuringExecutionBlocks: Boolean = true,
    val emergencyUnlockQuestions: Int = 5,
    val emergencyMinReflectionSeconds: Int = 45,
    val offlineFailsafeCountdownSeconds: Int = 180,
)
