package org.fossify.voicerecorder.activities

import android.content.Intent
import android.media.MediaRecorder
import android.os.Bundle
import org.fossify.commons.dialogs.ChangeDateTimeFormatDialog
import org.fossify.commons.dialogs.ConfirmationDialog
import org.fossify.commons.dialogs.RadioGroupDialog
import org.fossify.commons.extensions.beGone
import org.fossify.commons.extensions.beVisible
import org.fossify.commons.extensions.beVisibleIf
import org.fossify.commons.extensions.formatSize
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.humanizePath
import org.fossify.commons.extensions.toast
import org.fossify.commons.extensions.updateTextColors
import org.fossify.voicerecorder.helpers.Config
import org.fossify.voicerecorder.helpers.Profiles
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.commons.helpers.isQPlus
import org.fossify.commons.helpers.isTiramisuPlus
import org.fossify.commons.helpers.sumByInt
import org.fossify.commons.models.RadioItem
import org.fossify.voicerecorder.R
import org.fossify.voicerecorder.databinding.ActivitySettingsBinding
import org.fossify.voicerecorder.dialogs.MoveRecordingsDialog
import org.fossify.voicerecorder.extensions.config
import org.fossify.voicerecorder.extensions.deleteTrashedRecordings
import org.fossify.voicerecorder.extensions.getAllRecordings
import org.fossify.voicerecorder.extensions.hasRecordings
import org.fossify.voicerecorder.extensions.launchFolderPicker
import org.fossify.voicerecorder.helpers.BITRATES
import org.fossify.voicerecorder.helpers.DEFAULT_BITRATE
import org.fossify.voicerecorder.helpers.DEFAULT_SAMPLING_RATE
import org.fossify.voicerecorder.helpers.EXTENSION_M4A
import org.fossify.voicerecorder.helpers.EXTENSION_MP3
import org.fossify.voicerecorder.helpers.EXTENSION_OGG
import org.fossify.voicerecorder.helpers.SAMPLING_RATES
import org.fossify.voicerecorder.helpers.SAMPLING_RATE_BITRATE_LIMITS
import org.fossify.voicerecorder.models.Events
import org.greenrobot.eventbus.EventBus
import java.util.Locale
import kotlin.math.abs
import kotlin.system.exitProcess

class SettingsActivity : SimpleActivity() {
    private val audioProfile by lazy { intent.getStringExtra("audio_profile") }
    private val audioConfig by lazy { Config(this, audioProfile ?: Profiles(this).id) }
    private var recycleBinContentSize = 0
    private lateinit var binding: ActivitySettingsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupEdgeToEdge(padBottomSystem = listOf(binding.settingsNestedScrollview))
        setupMaterialScrollListener(binding.settingsNestedScrollview, binding.settingsAppbar)
        val onlyAudio = audioProfile != null
        binding.settingsAudioCard.beVisibleIf(onlyAudio)
        listOf(binding.settingsLinks, binding.settingsRecordCard, binding.settingsGeneralCard,
            binding.settingsTrashCard, binding.settingsThemeCard).forEach { it.beVisibleIf(!onlyAudio) }
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.settingsAppbar, NavigationIcon.Arrow)
        val p = Profiles(this)
        if (audioProfile != null) {
            binding.settingsToolbar.title = getString(R.string.recordly_quality)
            binding.settingsAudioSectionLabel.text = p.label(audioProfile!!)
            setupExtension()
            setupBitrate()
            setupSamplingRate()
            setupMicrophoneMode()
        } else {
            binding.profilesSummary.text = p.label() + "  ·  Files, limits and automation"
            binding.studioSummary.text = "Preview, labels, colors and size"
            binding.qualitySummary.text = "${config.getExtensionText()}  ·  ${config.bitrate/1000} kbps  ·  ${p.name()}"
            binding.profiles.setOnClickListener { startActivity(Intent(this,ProfilesActivity::class.java)) }
            binding.studio.setOnClickListener { startActivity(Intent(this,WidgetStudioActivity::class.java)) }
            binding.quality.setOnClickListener {
                startActivity(Intent(this,SettingsActivity::class.java).putExtra("audio_profile",p.id))
            }
            setupCustomizeColors()
            setupUseEnglish()
            setupLanguage()
            setupChangeDateTimeFormat()
            setupSaveRecordingsFolder()
            setupFilenamePattern()
            setupRecordAfterLaunch()
            setupKeepScreenOn()
            setupUseRecycleBin()
            setupEmptyRecycleBin()
        }
        updateTextColors(binding.settingsNestedScrollview)
        listOf(binding.settingsColorCustomizationSectionLabel, binding.settingsGeneralSettingsLabel,
            binding.settingsRecordingSectionLabel, binding.settingsAudioSectionLabel,
            binding.settingsRecycleBinLabel).forEach { it.setTextColor(getProperPrimaryColor()) }
    }

    private fun setupCustomizeColors() {
        binding.settingsColorCustomizationHolder.setOnClickListener {
            startCustomizationActivity()
        }
    }

    private fun setupUseEnglish() {
        binding.settingsUseEnglishHolder.beVisibleIf(
            (config.wasUseEnglishToggled || Locale.getDefault().language != "en")
                    && !isTiramisuPlus()
        )
        binding.settingsUseEnglish.isChecked = config.useEnglish
        binding.settingsUseEnglishHolder.setOnClickListener {
            binding.settingsUseEnglish.toggle()
            config.useEnglish = binding.settingsUseEnglish.isChecked
            exitProcess(0)
        }
    }

    private fun setupLanguage() {
        binding.settingsLanguage.text = Locale.getDefault().displayLanguage
        if (isTiramisuPlus()) {
            binding.settingsLanguageHolder.beVisible()
            binding.settingsLanguageHolder.setOnClickListener {
                launchChangeAppLanguageIntent()
            }
        } else {
            binding.settingsLanguageHolder.beGone()
        }
    }

    private fun setupChangeDateTimeFormat() {
        binding.settingsChangeDateTimeFormatHolder.setOnClickListener {
            ChangeDateTimeFormatDialog(this) {}
        }
    }

    private fun setupSaveRecordingsFolder() {
        binding.settingsSaveRecordingsLabel.text =
            getString(R.string.save_recordings_in)
        binding.settingsSaveRecordings.text = humanizePath(config.saveRecordingsFolder)
        binding.settingsSaveRecordingsHolder.setOnClickListener {
            val currentFolder = config.saveRecordingsFolder
            launchFolderPicker(currentFolder) { newFolder ->
                if (!newFolder.isNullOrEmpty()) {
                    ensureBackgroundThread {
                        val hasRecordings = hasRecordings()
                        runOnUiThread {
                            if (newFolder != currentFolder && hasRecordings) {
                                MoveRecordingsDialog(
                                    activity = this,
                                    previousFolder = currentFolder,
                                    newFolder = newFolder
                                ) {
                                    config.saveRecordingsFolder = newFolder
                                    binding.settingsSaveRecordings.text =
                                        humanizePath(config.saveRecordingsFolder)
                                }
                            } else {
                                config.saveRecordingsFolder = newFolder
                                binding.settingsSaveRecordings.text =
                                    humanizePath(config.saveRecordingsFolder)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun setupFilenamePattern() {
        binding.settingsFilenamePattern.text = config.filenamePattern
        binding.settingsFilenamePatternHolder.setOnClickListener {
            startActivity(Intent(this,ProfileEditorActivity::class.java))
        }
    }

    private fun setupExtension() {
        binding.settingsExtension.text = audioConfig.getExtensionText()
        binding.settingsExtensionHolder.setOnClickListener {
            val items = arrayListOf(
                RadioItem(EXTENSION_M4A, getString(R.string.m4a)),
                RadioItem(org.fossify.voicerecorder.helpers.EXTENSION_WAV, "WAV · PCM 16-bit"),
                RadioItem(EXTENSION_MP3, getString(R.string.mp3_experimental))
            )

            if (isQPlus()) {
                items.add(RadioItem(EXTENSION_OGG, getString(R.string.ogg_opus)))
            }

            RadioGroupDialog(this@SettingsActivity, items, audioConfig.extension) {
                audioConfig.extension = it as Int
                binding.settingsExtension.text = audioConfig.getExtensionText()
                adjustBitrate()
                adjustSamplingRate()
            }
        }
    }

    private fun setupBitrate() {
        binding.settingsBitrate.text = getBitrateText(audioConfig.bitrate)
        binding.settingsBitrateHolder.setOnClickListener {
            val items = BITRATES[audioConfig.extension]!!
                .map { RadioItem(it, getBitrateText(it)) } as ArrayList

            RadioGroupDialog(this@SettingsActivity, items, audioConfig.bitrate) {
                audioConfig.bitrate = it as Int
                binding.settingsBitrate.text = getBitrateText(audioConfig.bitrate)
                adjustSamplingRate()
            }
        }
    }

    private fun getBitrateText(value: Int): String {
        return getString(R.string.bitrate_value).format(value / 1000)
    }

    private fun adjustBitrate() {
        val availableBitrates = BITRATES[audioConfig.extension]!!
        if (!availableBitrates.contains(audioConfig.bitrate)) {
            val currentBitrate = audioConfig.bitrate
            val closestBitrate = availableBitrates.minByOrNull { abs(it - currentBitrate) }
                ?: DEFAULT_BITRATE

            audioConfig.bitrate = closestBitrate
            binding.settingsBitrate.text = getBitrateText(audioConfig.bitrate)
        }
    }

    private fun setupSamplingRate() {
        binding.settingsSamplingRate.text = getSamplingRateText(audioConfig.samplingRate)
        binding.settingsSamplingRateHolder.setOnClickListener {
            val items = getSamplingRatesArray()
                .map { RadioItem(it, getSamplingRateText(it)) } as ArrayList

            RadioGroupDialog(this@SettingsActivity, items, audioConfig.samplingRate) {
                audioConfig.samplingRate = it as Int
                binding.settingsSamplingRate.text = getSamplingRateText(audioConfig.samplingRate)
            }
        }
    }

    private fun getSamplingRateText(value: Int): String {
        return getString(R.string.sampling_rate_value).format(value)
    }

    private fun getSamplingRatesArray(): ArrayList<Int> {
        val baseRates = SAMPLING_RATES[audioConfig.extension]!!
        val limits = SAMPLING_RATE_BITRATE_LIMITS[audioConfig.extension]!!
        val filteredRates = baseRates.filter {
            audioConfig.bitrate in limits[it]!![0]..limits[it]!![1]
        } as ArrayList
        return filteredRates
    }

    private fun adjustSamplingRate() {
        val availableSamplingRates = getSamplingRatesArray()
        if (!availableSamplingRates.contains(audioConfig.samplingRate)) {
            if (availableSamplingRates.contains(DEFAULT_SAMPLING_RATE)) {
                audioConfig.samplingRate = DEFAULT_SAMPLING_RATE
            } else {
                audioConfig.samplingRate = availableSamplingRates.last()
            }
            binding.settingsSamplingRate.text = getSamplingRateText(audioConfig.samplingRate)
        }
    }

    private fun setupRecordAfterLaunch() {
        binding.settingsRecordAfterLaunch.isChecked = config.recordAfterLaunch
        binding.settingsRecordAfterLaunchHolder.setOnClickListener {
            binding.settingsRecordAfterLaunch.toggle()
            config.recordAfterLaunch = binding.settingsRecordAfterLaunch.isChecked
        }
    }

    private fun setupKeepScreenOn() {
        binding.settingsKeepScreenOn.isChecked = config.keepScreenOn
        binding.settingsKeepScreenOnHolder.setOnClickListener {
            binding.settingsKeepScreenOn.toggle()
            config.keepScreenOn = binding.settingsKeepScreenOn.isChecked
        }
    }

    private fun setupUseRecycleBin() {
        updateRecycleBinButtons()
        binding.settingsUseRecycleBin.isChecked = config.useRecycleBin
        binding.settingsUseRecycleBinHolder.setOnClickListener {
            binding.settingsUseRecycleBin.toggle()
            config.useRecycleBin = binding.settingsUseRecycleBin.isChecked
            updateRecycleBinButtons()
        }
    }

    private fun updateRecycleBinButtons() {
        binding.settingsEmptyRecycleBinHolder.beVisibleIf(config.useRecycleBin)
    }

    private fun setupEmptyRecycleBin() {
        ensureBackgroundThread {
            try {
                recycleBinContentSize = getAllRecordings(trashed = true).sumByInt { it.size }
            } catch (_: Exception) {
            }

            runOnUiThread {
                binding.settingsEmptyRecycleBinSize.text = recycleBinContentSize.formatSize()
            }
        }

        binding.settingsEmptyRecycleBinHolder.setOnClickListener {
            if (recycleBinContentSize == 0) {
                toast(org.fossify.commons.R.string.recycle_bin_empty)
            } else {
                ConfirmationDialog(
                    activity = this,
                    message = "",
                    messageId = org.fossify.commons.R.string.empty_recycle_bin_confirmation,
                    positive = org.fossify.commons.R.string.yes,
                    negative = org.fossify.commons.R.string.no
                ) {
                    ensureBackgroundThread {
                        deleteTrashedRecordings()
                        runOnUiThread {
                            recycleBinContentSize = 0
                            binding.settingsEmptyRecycleBinSize.text = 0.formatSize()
                            EventBus.getDefault().post(Events.RecordingTrashUpdated())
                        }
                    }
                }
            }
        }
    }

    private fun setupMicrophoneMode() {
        binding.settingsMicrophoneMode.text = audioConfig.getMicrophoneModeText(audioConfig.microphoneMode)
        binding.settingsMicrophoneModeHolder.setOnClickListener {
            if (audioConfig.wasMicModeWarningShown) {
                showMicrophoneModeDialog()
            } else {
                ConfirmationDialog(
                    activity = this,
                    dialogTitle = getString(R.string.microphone_mode),
                    message = getString(R.string.change_microphone_mode_confirmation),
                    negative = 0,
                    positive = org.fossify.commons.R.string.ok
                ) {
                    audioConfig.wasMicModeWarningShown = true
                    showMicrophoneModeDialog()
                }
            }
        }
    }

    private fun showMicrophoneModeDialog() {
        val items = getMediaRecorderAudioSources()
            .map { microphoneMode ->
                RadioItem(
                    id = microphoneMode,
                    title = audioConfig.getMicrophoneModeText(microphoneMode)
                )
            } as ArrayList

        RadioGroupDialog(
            activity = this@SettingsActivity,
            items = items,
            checkedItemId = audioConfig.microphoneMode
        ) {
            audioConfig.microphoneMode = it as Int
            binding.settingsMicrophoneMode.text = audioConfig.getMicrophoneModeText(audioConfig.microphoneMode)
        }
    }

    private fun getMediaRecorderAudioSources(): List<Int> {
        return buildList {
            add(MediaRecorder.AudioSource.DEFAULT)
            add(MediaRecorder.AudioSource.CAMCORDER)
            add(MediaRecorder.AudioSource.VOICE_COMMUNICATION)

            if (isQPlus()) {
                add(MediaRecorder.AudioSource.VOICE_PERFORMANCE)
            }

            add(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            add(MediaRecorder.AudioSource.UNPROCESSED)
        }
    }
}
