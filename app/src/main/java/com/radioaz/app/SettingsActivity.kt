package com.radioaz.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.materialswitch.MaterialSwitch

class SettingsActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var tvOverlayStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        prefs.applyTheme()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        val btnClose = findViewById<TextView>(R.id.btnCloseSettings)
        val rgTheme = findViewById<RadioGroup>(R.id.rgTheme)
        val rgLang = findViewById<RadioGroup>(R.id.rgLanguage)
        val rgDeviceProfile = findViewById<RadioGroup>(R.id.rgDeviceProfile)
        val rgMobile = findViewById<RadioGroup>(R.id.rgMobileData)
        val rgNav = findViewById<RadioGroup>(R.id.rgNavFocus)
        val swAutoPlay = findViewById<MaterialSwitch>(R.id.swAutoPlay)
        val swOpenOnBoot = findViewById<MaterialSwitch>(R.id.swOpenOnBoot)
        val swAutoLevel = findViewById<MaterialSwitch>(R.id.swAutoVolumeLevel)
        val tvAutoLevelStrength = findViewById<TextView>(R.id.tvAutoLevelStrength)
        val sbAutoLevelStrength = findViewById<SeekBar>(R.id.sbAutoLevelStrength)
        val swWeather = findViewById<MaterialSwitch>(R.id.swWeatherEnabled)
        val btnWeatherCity = findViewById<View>(R.id.btnWeatherCity)
        val tvWeatherCityValue = findViewById<TextView>(R.id.tvWeatherCityValue)
        val swPanelLock = findViewById<MaterialSwitch>(R.id.swPanelLock)
        val btnOverlaySetup = findViewById<View>(R.id.btnOverlaySetup)
        tvOverlayStatus = findViewById(R.id.tvOverlayStatus)
        val tvAlphaLabel = findViewById<TextView>(R.id.tvPanelAlphaLabel)
        val sbAlpha = findViewById<SeekBar>(R.id.sbPanelAlpha)
        val tvNowStation = findViewById<TextView>(R.id.tvNowStation)
        val tvNowBitrate = findViewById<TextView>(R.id.tvNowBitrate)
        val tvNowTraffic = findViewById<TextView>(R.id.tvNowTraffic)
        val btnAuthorEmail = findViewById<View>(R.id.btnAuthorEmail)
        val btnSoundHelp = findViewById<View>(R.id.btnSoundHelp)
        val btnPanelHelp = findViewById<View>(R.id.btnPanelHelp)

        // Theme
        when (prefs.themeMode) {
            1 -> rgTheme.check(R.id.rbThemeLight)
            2 -> rgTheme.check(R.id.rbThemeAuto)
            else -> rgTheme.check(R.id.rbThemeDark)
        }
        rgTheme.setOnCheckedChangeListener { _, checkedId ->
            val newTheme = when (checkedId) {
                R.id.rbThemeLight -> 1
                R.id.rbThemeAuto -> 2
                else -> 0
            }
            if (newTheme != prefs.themeMode) {
                prefs.themeMode = newTheme
                prefs.applyTheme()
                recreate()
            }
        }

        // Language
        when (prefs.languageCode) {
            "az" -> rgLang.check(R.id.rbLangAz)
            "en" -> rgLang.check(R.id.rbLangEn)
            else -> rgLang.check(R.id.rbLangRu)
        }
        rgLang.setOnCheckedChangeListener { _, checkedId ->
            val newLang = when (checkedId) {
                R.id.rbLangAz -> "az"
                R.id.rbLangEn -> "en"
                else -> "ru"
            }
            if (newLang != prefs.languageCode) {
                prefs.languageCode = newLang
                prefs.applyLanguage()
                val cIdx = prefs.weatherCityIndex.coerceIn(0, WeatherHelper.cities.lastIndex)
                tvWeatherCityValue.text = WeatherHelper.cities[cIdx].localizedName(newLang)
            }
        }

        // Device Profile ("phone" / "car")
        if (prefs.deviceProfile == "phone") {
            rgDeviceProfile.check(R.id.rbProfilePhone)
        } else {
            rgDeviceProfile.check(R.id.rbProfileCar)
        }
        rgDeviceProfile.setOnCheckedChangeListener { _, checkedId ->
            prefs.deviceProfile = if (checkedId == R.id.rbProfilePhone) "phone" else "car"
            Toast.makeText(
                this,
                if (prefs.deviceProfile == "phone") "Режим: Телефон" else "Режим: Автомобиль",
                Toast.LENGTH_SHORT
            ).show()
        }

        // Mobile Internet
        if (prefs.mobileDataMode == 1) {
            rgMobile.check(R.id.rbMobileSave)
        } else {
            rgMobile.check(R.id.rbMobileFull)
        }
        rgMobile.setOnCheckedChangeListener { _, checkedId ->
            val newMode = if (checkedId == R.id.rbMobileSave) 1 else 0
            if (newMode != prefs.mobileDataMode) {
                prefs.mobileDataMode = newMode
                RadioService.reloadPlaylist(this)
            }
        }

        // Weather
        swWeather.isChecked = prefs.weatherEnabled
        swWeather.setOnCheckedChangeListener { _, isChecked ->
            prefs.weatherEnabled = isChecked
        }
        val curCityIdx = prefs.weatherCityIndex.coerceIn(0, WeatherHelper.cities.lastIndex)
        tvWeatherCityValue.text = WeatherHelper.cities[curCityIdx].localizedName(prefs.languageCode)
        btnWeatherCity.setOnClickListener {
            val lang = prefs.languageCode
            val names = WeatherHelper.cities.map { it.localizedName(lang) }.toTypedArray()
            val dlgTitle = when (lang) {
                "az" -> "Şəhəri seçin"
                "en" -> "Select city"
                else -> "Выберите город"
            }
            val cancelTxt = when (lang) {
                "az" -> "Ləğv et"
                "en" -> "Cancel"
                else -> "Отмена"
            }
            AlertDialog.Builder(this)
                .setTitle(dlgTitle)
                .setSingleChoiceItems(names, prefs.weatherCityIndex.coerceIn(0, WeatherHelper.cities.lastIndex)) { dlg, which ->
                    prefs.weatherCityIndex = which
                    tvWeatherCityValue.text = WeatherHelper.cities[which].localizedName(lang)
                    WeatherHelper.clearCache()
                    dlg.dismiss()
                }
                .setNegativeButton(cancelTxt, null)
                .show()
        }

        // Audio leveling
        swAutoLevel.isChecked = prefs.autoVolumeLeveling
        swAutoLevel.setOnCheckedChangeListener { _, isChecked ->
            prefs.autoVolumeLeveling = isChecked
            RadioService.refreshAudioLeveling()
        }
        val curLvlPct = prefs.autoVolumeLevelPercent
        tvAutoLevelStrength.text = "Сила автовыравнивания: $curLvlPct%"
        sbAutoLevelStrength.progress = curLvlPct
        sbAutoLevelStrength.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                tvAutoLevelStrength.text = "Сила автовыравнивания: $p%"
                if (fromUser) {
                    prefs.autoVolumeLevelPercent = p
                    RadioService.refreshAudioLeveling()
                }
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        // Car switches
        swAutoPlay.isChecked = prefs.autoPlayOnStart
        swAutoPlay.setOnCheckedChangeListener { _, isChecked ->
            prefs.autoPlayOnStart = isChecked
        }

        swOpenOnBoot.isChecked = prefs.openOnBoot
        swOpenOnBoot.setOnCheckedChangeListener { _, isChecked ->
            prefs.openOnBoot = isChecked
        }

        // Floating panel overlay permission
        btnOverlaySetup.setOnClickListener {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } catch (_: Exception) {
                Toast.makeText(this, "Разрешите «Поверх других окон» для RadioAz в настройках", Toast.LENGTH_LONG).show()
            }
        }

        // Panel Transparency (30..100%)
        val curAlpha = prefs.panelAlphaPercent
        tvAlphaLabel.text = "Непрозрачность фона панели: $curAlpha%"
        sbAlpha.max = 70
        sbAlpha.progress = (curAlpha - 30).coerceIn(0, 70)
        sbAlpha.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                val pct = p + 30
                tvAlphaLabel.text = "Непрозрачность фона панели: $pct%"
                if (fromUser) {
                    prefs.panelAlphaPercent = pct
                    FloatingPanelService.updateTransparency()
                }
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        swPanelLock.isChecked = prefs.panelLocked
        swPanelLock.setOnCheckedChangeListener { _, isChecked ->
            prefs.panelLocked = isChecked
        }

        // Navigator / Reverse focus mode
        when (prefs.navFocusMode) {
            1 -> rgNav.check(R.id.rbNavPause)
            2 -> rgNav.check(R.id.rbNavIgnore)
            else -> rgNav.check(R.id.rbNavDuck)
        }
        rgNav.setOnCheckedChangeListener { _, checkedId ->
            prefs.navFocusMode = when (checkedId) {
                R.id.rbNavPause -> 1
                R.id.rbNavIgnore -> 2
                else -> 0
            }
        }

        // Now playing info
        tvNowStation.text = RadioService.currentStationName
        val br = RadioService.currentBitrateKbps
        if (br > 0) {
            tvNowBitrate.text = "Прямой эфир • $br кбит/с"
            val mbPerHour = (br * 3600) / (8 * 1024)
            tvNowTraffic.text = "~$mbPerHour MB/h"
        } else {
            tvNowBitrate.text = "Прямой эфир • 128 кбит/с"
            tvNowTraffic.text = "~56 MB/h"
        }

        // Author Email
        btnAuthorEmail.setOnClickListener {
            val email = "rashad.mamedov@gmail.com"
            AlertDialog.Builder(this)
                .setTitle("E-Mail разработчика")
                .setMessage(email)
                .setPositiveButton("Скопировать") { _, _ ->
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("E-Mail", email))
                    Toast.makeText(this, "Скопировано: $email", Toast.LENGTH_SHORT).show()
                }
                .setNeutralButton("Написать") { _, _ ->
                    try {
                        startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$email")))
                    } catch (_: Exception) {
                    }
                }
                .setNegativeButton("Закрыть", null)
                .show()
        }

        // Help dialogs
        btnSoundHelp.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Как настроить звук")
                .setMessage(
                    "• Автовыравнивание (0–100%): подтягивает тихие станции, чтобы громкость была ровной на всех каналах.\n\n" +
                    "• Громкость отдельной станции (50–150%): откройте «Изменить» на главном экране и нажмите карандаш напротив нужной станции.\n\n" +
                    "• Пресеты эквалайзера: нажмите иконку эквалайзера вверху главного экрана — доступны готовые профили (Рок, Поп, Бас, Вокал) и ручная настройка.\n\n" +
                    "• Реакция на навигатор: выберите ниже, приглушать ли радио или ставить на паузу во время подсказок Waze."
                )
                .setPositiveButton("Понятно", null)
                .show()
        }

        btnPanelHelp.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Как пользоваться плавающей панелью")
                .setMessage(
                    "• Запуск: нажмите на ярлык Waze (или другой программы) справа на главном экране — откроется приложение, а поверх него появится панель RadioAz.\n\n" +
                    "• Перемещение: потяните пальцем за верхнюю шапку с часами и погодой.\n\n" +
                    "• Изменение размера: потяните за правый нижний уголок панели (размер и место сохраняются автоматически).\n\n" +
                    "• Замок (🔒): удерживайте верхнюю шапку 1 секунду, чтобы зафиксировать панель в дороге.\n\n" +
                    "• Кнопки внизу: ⤢ — развернуть RadioAz на весь экран, — — свернуть в плавающий кружок, ✕ — закрыть панель (радио продолжит играть).\n\n" +
                    "• Если панель не появляется на телефоне (Android 14 / HyperOS): откройте Настройки телефона → Приложения → RadioAz → ⋮ → «Разрешить ограниченные настройки», затем включите «Поверх других окон» и «Всплывающие окна в фоне»."
                )
                .setPositiveButton("Понятно", null)
                .show()
        }

        findViewById<TextView>(R.id.tvNowBitrate)?.setOnClickListener {
            UpdateChecker.checkForUpdates(this, silentIfUpToDate = false)
        }
        btnClose.setOnClickListener { finish() }
    }

    override fun onResume() {
        super.onResume()
        tvOverlayStatus.text = if (Settings.canDrawOverlays(this)) "Разрешено" else "Включить"
    }
}
