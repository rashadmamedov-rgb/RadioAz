package com.radioaz.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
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

    private fun tr(az: String, ru: String, en: String): String {
        return when (prefs.languageCode) {
            "az" -> az
            "en" -> en
            else -> ru
        }
    }

    private fun setTextIfPresent(idName: String, text: String) {
        val id = resources.getIdentifier(idName, "id", packageName)
        if (id != 0) {
            findViewById<View>(id)?.let { v ->
                if (v is TextView) {
                    v.text = text
                }
            }
        }
    }

    private fun applyXmlLabelsByLanguage() {
        // Заголовок экрана и разделов (если такие ID есть в activity_settings.xml)
        setTextIfPresent("tvSettingsTitle", tr("Ayarlar", "Настройки", "Settings"))
        setTextIfPresent("tvSectionAppearance", tr("GÖRÜNÜŞ", "ОФОРМЛЕНИЕ", "APPEARANCE"))
        setTextIfPresent("tvSectionLanguage", tr("DİL", "ЯЗЫК", "LANGUAGE"))
        setTextIfPresent("tvSectionDevice", tr("CİHAZ VƏ ŞƏBƏKƏ", "УСТРОЙСТВО И СЕТЬ", "DEVICE & NETWORK"))
        setTextIfPresent("tvSectionWeather", tr("HAVA", "ПОГОДА", "WEATHER"))
        setTextIfPresent("tvSectionSound", tr("SƏS VƏ EKVALAYZER", "ЗВУК И ЭКВАЛАЙЗЕР", "SOUND & AUDIO"))
        setTextIfPresent("tvSectionCar", tr("AVTOMOBİL REJİMİ", "АВТОМОБИЛЬНЫЙ РЕЖИМ", "CAR MODE"))
        setTextIfPresent("tvSectionPanel", tr("ÜZƏN PANEL", "ПЛАВАЮЩАЯ ПАНЕЛЬ", "FLOATING PANEL"))
        setTextIfPresent("tvSectionInfo", tr("MƏLUMAT VƏ YARDIM", "ИНФОРМАЦИЯ И СПРАВКА", "INFO & HELP"))

        // Радиокнопки темы оформления
        setTextIfPresent("rbThemeLight", tr("İşıqlı", "Светлая", "Light"))
        setTextIfPresent("rbThemeDark", tr("Qaranlıq", "Тёмная", "Dark"))
        setTextIfPresent("rbThemeAuto", tr("Avtomatik", "Авто", "Auto"))

        // Радиокнопки стиля экрана
        setTextIfPresent("tvLayoutStyleLabel", tr("Ekran üslubu", "Стиль экрана", "Screen style"))
        setTextIfPresent("rbLayoutClassic", tr("Klassik", "Классический", "Classic"))
        setTextIfPresent("rbLayoutGrid", tr("Plitkalar şəbəkəsi", "Сетка плиток", "Tile Grid"))

        // Радиокнопки режима устройства
        setTextIfPresent("tvDeviceProfileLabel", tr("Cihaz rejimi", "Режим устройства", "Device mode"))
        setTextIfPresent("rbProfilePhone", tr("Telefon", "Телефон", "Phone"))
        setTextIfPresent("rbProfileCar", tr("Avtomobil", "Автомобиль", "Car"))

        // Мобильный интернет
        setTextIfPresent("tvMobileDataLabel", tr("Mobil internet", "Мобильный интернет", "Mobile data"))
        setTextIfPresent("rbMobileFull", tr("Standart", "Обычный", "Standard"))
        setTextIfPresent("rbMobileSave", tr("Trafikə qənaət", "Экономия трафика", "Data saver"))

        // Навигатор / фокус
        setTextIfPresent("tvNavFocusLabel", tr("Naviqator səs reaksiyası", "Реакция на навигатор", "Navigation audio focus"))
        setTextIfPresent("rbNavDuck", tr("Səsi azalt", "Приглушать", "Duck"))
        setTextIfPresent("rbNavPause", tr("Fasilə ver", "Ставить на паузу", "Pause"))
        setTextIfPresent("rbNavIgnore", tr("Nəzərə alma", "Игнорировать", "Ignore"))

        // Переключатели (MaterialSwitch)
        setTextIfPresent("swWeatherEnabled", tr("Hava vidjeti", "Виджет погоды", "Weather widget"))
        setTextIfPresent("tvWeatherCityLabel", tr("Hava şəhəri", "Город погоды", "Weather city"))
        setTextIfPresent("swAutoVolumeLevel", tr("Səsin avtobərabərləşdirilməsi", "Автовыравнивание громкости", "Auto volume leveling"))
        setTextIfPresent("swAutoPlay", tr("Açılışda avtomatik başlat", "Автозапуск при открытии", "Auto-play on launch"))
        setTextIfPresent("swOpenOnBoot", tr("Cihaz qoşulanda aç", "Открывать при подключении", "Open on connect"))
        setTextIfPresent("btnOverlaySetup", tr("Digər pəncərələrin üzərində icazə", "Разрешение поверх окон", "Display over other apps"))
        setTextIfPresent("swPanelLock", tr("Paneli kilidlə", "Заблокировать панель", "Lock panel position"))

        // Кнопки информации и справки
        setTextIfPresent("btnAuthorEmail", tr("Müəllifin E-Mail ünvanı", "E-Mail разработчика", "Developer E-Mail"))
        setTextIfPresent("btnSoundHelp", tr("Səsi necə tənzimləməli", "Как настроить звук", "How to adjust sound"))
        setTextIfPresent("btnPanelHelp", tr("Üzən paneldən necə istifadə etməli", "Как пользоваться плавающей панелью", "How to use floating panel"))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        prefs.applyLanguage()
        prefs.applyTheme()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        applyXmlLabelsByLanguage()

        val btnClose = findViewById<TextView>(R.id.btnCloseSettings)
        val rgTheme = findViewById<RadioGroup>(R.id.rgTheme)
        val rgLayoutStyle = findViewById<RadioGroup>(R.id.rgLayoutStyle)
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
        val tvAppVersion = findViewById<TextView>(R.id.tvAppVersion)

        btnClose.text = tr("Bağla", "Закрыть", "Close")
        tvAppVersion?.text = tr(
            "Versiya ${BuildConfig.VERSION_NAME}",
            "Версия ${BuildConfig.VERSION_NAME}",
            "Version ${BuildConfig.VERSION_NAME}"
        )

        // Theme (Light / Dark / Auto)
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

        // Screen layout style: 0 = Classic, 1 = Tile Grid
        if (prefs.layoutStyle == 1) {
            rgLayoutStyle.check(R.id.rbLayoutGrid)
        } else {
            rgLayoutStyle.check(R.id.rbLayoutClassic)
        }
        rgLayoutStyle.setOnCheckedChangeListener { _, checkedId ->
            val newStyle = if (checkedId == R.id.rbLayoutGrid) 1 else 0
            if (newStyle != prefs.layoutStyle) {
                prefs.layoutStyle = newStyle
                val msg = if (newStyle == 1) {
                    tr("Tema: Plitkalar şəbəkəsi", "Тема: Сетка плиток", "Theme: Tile Grid")
                } else {
                    tr("Tema: Klassik", "Тема: Классическая", "Theme: Classic")
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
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
                recreate()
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
            val msg = if (prefs.deviceProfile == "phone") {
                tr("Rejim: Telefon", "Режим: Телефон", "Mode: Phone")
            } else {
                tr("Rejim: Avtomobil", "Режим: Автомобиль", "Mode: Car")
            }
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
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
            val l = prefs.languageCode
            val names = WeatherHelper.cities.map { it.localizedName(l) }.toTypedArray()
            AlertDialog.Builder(this)
                .setTitle(tr("Şəhəri seçin", "Выберите город", "Select city"))
                .setSingleChoiceItems(names, prefs.weatherCityIndex.coerceIn(0, WeatherHelper.cities.lastIndex)) { dlg, which ->
                    prefs.weatherCityIndex = which
                    tvWeatherCityValue.text = WeatherHelper.cities[which].localizedName(l)
                    WeatherHelper.clearCache()
                    dlg.dismiss()
                }
                .setNegativeButton(tr("Ləğv et", "Отмена", "Cancel"), null)
                .show()
        }

        // Audio leveling
        swAutoLevel.isChecked = prefs.autoVolumeLeveling
        swAutoLevel.setOnCheckedChangeListener { _, isChecked ->
            prefs.autoVolumeLeveling = isChecked
            RadioService.refreshAudioLeveling()
        }
        val curLvlPct = prefs.autoVolumeLevelPercent
        tvAutoLevelStrength.text = tr(
            "Avtobərabərləşdirmə gücü: $curLvlPct%",
            "Сила автовыравнивания: $curLvlPct%",
            "Auto-leveling strength: $curLvlPct%"
        )
        sbAutoLevelStrength.progress = curLvlPct
        sbAutoLevelStrength.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                tvAutoLevelStrength.text = tr(
                    "Avtobərabərləşdirmə gücü: $p%",
                    "Сила автовыравнивания: $p%",
                    "Auto-leveling strength: $p%"
                )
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
                Toast.makeText(
                    this,
                    tr(
                        "Ayarlarda RadioAz üçün «Digər pəncərələrin üzərində» icazəsini aktiv edin",
                        "Разрешите «Поверх других окон» для RadioAz в настройках",
                        "Allow 'Display over other apps' for RadioAz in settings"
                    ),
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        // Panel Transparency (30..100%)
        val curAlpha = prefs.panelAlphaPercent
        tvAlphaLabel.text = tr(
            "Panel fonunun qeyri-şəffaflığı: $curAlpha%",
            "Непрозрачность фона панели: $curAlpha%",
            "Panel background opacity: $curAlpha%"
        )
        sbAlpha.max = 70
        sbAlpha.progress = (curAlpha - 30).coerceIn(0, 70)
        sbAlpha.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                val pct = p + 30
                tvAlphaLabel.text = tr(
                    "Panel fonunun qeyri-şəffaflığı: $pct%",
                    "Непрозрачность фона панели: $pct%",
                    "Panel background opacity: $pct%"
                )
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
        val liveLabel = tr("Canlı yayım", "Прямой эфир", "Live")
        val kbpsUnit = tr("kbit/s", "кбит/с", "kbps")
        if (br > 0) {
            tvNowBitrate.text = "$liveLabel • $br $kbpsUnit"
            val mbPerHour = (br * 3600) / (8 * 1024)
            tvNowTraffic.text = "~$mbPerHour MB/h"
        } else {
            tvNowBitrate.text = "$liveLabel • 128 $kbpsUnit"
            tvNowTraffic.text = "~56 MB/h"
        }

        // Author Email
        btnAuthorEmail.setOnClickListener {
            val email = "rashad.mamedov@gmail.com"
            AlertDialog.Builder(this)
                .setTitle(tr("Tərtibatçının E-Mail ünvanı", "E-Mail разработчика", "Developer E-Mail"))
                .setMessage(email)
                .setPositiveButton(tr("Kopyala", "Скопировать", "Copy")) { _, _ ->
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("E-Mail", email))
                    Toast.makeText(
                        this,
                        tr("Kopyalandı: $email", "Скопировано: $email", "Copied: $email"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                .setNeutralButton(tr("Yaz", "Написать", "Email")) { _, _ ->
                    try {
                        startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$email")))
                    } catch (_: Exception) {
                    }
                }
                .setNegativeButton(tr("Bağla", "Закрыть", "Close"), null)
                .show()
        }

        // Help dialogs
        btnSoundHelp.setOnClickListener {
            val msg = tr(
                "• Avtobərabərləşdirmə (0–100%): səsi zəif olan kanalları qaldırır ki, bütün stansiyalarda səs səviyyəsi bərabər olsun.\n\n" +
                    "• Ayrı kanalın səsi (50–150%): əsas ekranda «Dəyişdir» bölməsini açın və lazımi kanalın qarşısındakı qələm işarəsinə toxunun.\n\n" +
                    "• Ekvalayzer profilləri: əsas ekranın yuxarısında ekvalayzer ikonuna toxunun — hazır profillər (Rock, Pop, Bass, Vocal) və əl ilə tənzimləmə mövcuddur.\n\n" +
                    "• Naviqatora reaksiya: Waze göstərişləri zamanı radionun səsinin azaldılmasını və ya fasiləyə qoyulmasını seçin.",
                "• Автовыравнивание (0–100%): подтягивает тихие станции, чтобы громкость была ровной на всех каналах.\n\n" +
                    "• Громкость отдельной станции (50–150%): откройте «Изменить» на главном экране и нажмите карандаш напротив нужной станции.\n\n" +
                    "• Пресеты эквалайзера: нажмите иконку эквалайзера вверху главного экрана — доступны готовые профили (Рок, Поп, Бас, Вокал) и ручная настройка.\n\n" +
                    "• Реакция на навигатор: выберите ниже, приглушать ли радио или ставить на паузу во время подсказок Waze.",
                "• Auto-leveling (0–100%): boosts quiet stations so volume stays balanced across all channels.\n\n" +
                    "• Per-station volume (50–150%): open 'Edit' on the main screen and tap the pencil icon next to the station.\n\n" +
                    "• Equalizer presets: tap the equalizer icon at the top of the main screen for ready profiles (Rock, Pop, Bass, Vocal) and manual tuning.\n\n" +
                    "• Navigation reaction: choose whether to duck or pause radio playback during Waze voice prompts."
            )
            AlertDialog.Builder(this)
                .setTitle(tr("Səsi necə tənzimləməli", "Как настроить звук", "How to adjust sound"))
                .setMessage(msg)
                .setPositiveButton(tr("Aydındır", "Понятно", "Got it"), null)
                .show()
        }

        btnPanelHelp.setOnClickListener {
            val msg = tr(
                "• İşə salma: əsas ekranda sağdakı Waze (və ya digər tətbiq) qısayoluna toxunun — tətbiq açılacaq və üzərində RadioAz paneli görünəcək.\n\n" +
                    "• Yerdəyişmə: saat və hava olan yuxarı başlıqdan tutub sürüşdürün.\n\n" +
                    "• Ölçü dəyişmə: panelin sağ aşağı küncündən dartın (ölçü və yer avtomatik yadda saxlanılır).\n\n" +
                    "• Kilid (🔒): yolda paneli sabit saxlamaq üçün yuxarı başlıqdan 1 saniyə basıb saxlayın.\n\n" +
                    "• Aşağı düymələr: ⤢ — RadioAz-ı tam ekrana açmaq, — — dairəvi nişana yığmaq, ✕ — paneli bağlamaq (radio oxumağa davam edir).",
                "• Запуск: нажмите на ярлык Waze (или другой программы) справа на главном экране — откроется приложение, а поверх него появится панель RadioAz.\n\n" +
                    "• Перемещение: потяните пальцем за верхнюю шапку с часами и погодой.\n\n" +
                    "• Изменение размера: потяните за правый нижний уголок панели (размер и место сохраняются автоматически).\n\n" +
                    "• Замок (🔒): удерживайте верхнюю шапку 1 секунду, чтобы зафиксировать панель в дороге.\n\n" +
                    "• Кнопки внизу: ⤢ — развернуть RadioAz на весь экран, — — свернуть в плавающий кружок, ✕ — закрыть панель (радио продолжит играть).",
                "• Launch: tap the Waze shortcut (or another app) on the right of the main screen to launch the app with the RadioAz panel overlaid.\n\n" +
                    "• Move: drag the top header bar showing clock and weather.\n\n" +
                    "• Resize: drag the bottom-right corner of the panel (size and position are saved automatically).\n\n" +
                    "• Lock (🔒): press and hold the top header for 1 second to lock the panel while driving.\n\n" +
                    "• Bottom buttons: ⤢ expands RadioAz to fullscreen, — minimizes to a floating bubble, ✕ closes the panel while playback continues."
            )
            AlertDialog.Builder(this)
                .setTitle(tr("Üzən paneldən necə istifadə etməli", "Как пользоваться плавающей панелью", "How to use floating panel"))
                .setMessage(msg)
                .setPositiveButton(tr("Aydındır", "Понятно", "Got it"), null)
                .show()
        }

        findViewById<TextView>(R.id.tvNowBitrate)?.setOnClickListener {
            UpdateChecker.checkForUpdates(this, silentIfUpToDate = false)
        }
        btnClose.setOnClickListener { finish() }
    }

    override fun onResume() {
        super.onResume()
        val l = prefs.languageCode
        tvOverlayStatus.text = if (Settings.canDrawOverlays(this)) {
            when (l) {
                "az" -> "İcazə verilib"
                "en" -> "Allowed"
                else -> "Разрешено"
            }
        } else {
            when (l) {
                "az" -> "Aktiv et"
                "en" -> "Enable"
                else -> "Включить"
            }
        }
    }
}
