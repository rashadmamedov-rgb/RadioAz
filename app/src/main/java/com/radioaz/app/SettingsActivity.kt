package com.radioaz.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.materialswitch.MaterialSwitch

class SettingsActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var tvOverlayStatus: TextView
    private var tvWazeListenerStatus: TextView? = null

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
        setTextIfPresent("tvSettingsTitle", tr("Ayarlar", "Настройки", "Settings"))
        setTextIfPresent("tvSectionAppearance", tr("GÖRÜNÜŞ", "ОФОРМЛЕНИЕ", "APPEARANCE"))
        setTextIfPresent("tvSectionLayoutStyle", tr("EKRAN ÜSLUBU", "ТЕМА ЭКРАНА", "SCREEN THEME"))
        setTextIfPresent("tvSectionLanguage", tr("DİL", "ЯЗЫК", "LANGUAGE"))
        setTextIfPresent("tvSectionDevice", tr("CİHAZ REJİMİ", "РЕЖИМ УСТРОЙСТВА", "DEVICE MODE"))
        setTextIfPresent("tvSectionWeather", tr("HAVA", "ПОГОДА", "WEATHER"))
        setTextIfPresent("tvSectionSound", tr("SƏS VƏ GURULTU", "ЗВУК И ГРОМКОСТЬ", "SOUND & VOLUME"))
        setTextIfPresent("tvSectionMobileData", tr("MOBİL İNTERNET", "МОБИЛЬНЫЙ ИНТЕРНЕТ", "MOBILE DATA"))
        setTextIfPresent("tvSectionPanel", tr("WAZE ÜZƏRİNDƏ ÜZƏN PANEL", "ПЛАВАЮЩАЯ ПАНЕЛЬ ПОВЕРХ WAZE", "FLOATING PANEL OVER WAZE"))
        setTextIfPresent("tvSectionCar", tr("AVTOMOBİL", "АВТОМОБИЛЬ", "CAR"))
        setTextIfPresent("tvSectionNavFocus", tr("NAVİQATOR VƏ GERİ HƏRƏKƏT REAKSİYASI", "РЕАКЦИЯ НА НАВИГАТОР И ЗАДНИЙ ХОД", "NAVIGATION & REVERSE REACTION"))
        setTextIfPresent("tvSectionNowPlaying", tr("İNDİ EFİRDƏ", "СЕЙЧАС В ЭФИРЕ", "NOW ON AIR"))
        setTextIfPresent("tvSectionAuthor", tr("MÜƏLLİF", "АВТОР", "AUTHOR"))

        // Theme radio buttons
        setTextIfPresent("rbThemeLight", tr("İşıqlı", "Светлое", "Light"))
        setTextIfPresent("rbThemeDark", tr("Qaranlıq", "Тёмное", "Dark"))
        setTextIfPresent("rbThemeAuto", tr("Avtomatik (avtomobildəki kimi)", "Авто (как в автомобиле)", "Auto (follow system)"))

        // Screen style radio buttons
        setTextIfPresent("rbLayoutClassic", tr("Klassik", "Классическая", "Classic"))
        setTextIfPresent("rbLayoutGrid", tr("Plitkalar şəbəkəsi", "Сетка плиток", "Tile Grid"))

        // Device profile radio buttons
        setTextIfPresent("rbProfilePhone", tr("Telefon", "Телефон", "Phone"))
        setTextIfPresent("rbProfileCar", tr("Avtomobil / Planşet", "Автомобиль / Планшет", "Car / Tablet"))

        // Weather
        setTextIfPresent("swWeatherEnabled", tr("RadioAz və paneldə havanı göstər", "Показывать погоду в RadioAz и панели", "Show weather in RadioAz and panel"))
        setTextIfPresent("tvWeatherCityLabel", tr("Şəhər", "Город", "City"))

        // Sound & volume
        setTextIfPresent("swAutoVolumeLevel", tr("Kanalların səsini avtobərabərləşdir", "Автовыравнивание громкости каналов", "Auto-level channel volume"))
        setTextIfPresent("tvSoundHelpLabel", tr("Səsi necə tənzimləməli?", "Как настроить звук?", "How to adjust sound?"))
        setTextIfPresent(
            "tvSoundHint",
            tr(
                "Hər stansiyanın fərdi səsi (50–150%) «Dəyişdir» ekranında, hazır profillər isə ekvalayzerdə tənzimlənir.",
                "Индивидуальная громкость каждой станции (50–150%) настраивается в экране «Изменить», а пресеты — в эквалайзере.",
                "Individual station volume (50–150%) is configured in 'Edit', and presets are in the equalizer."
            )
        )

        // Mobile data
        setTextIfPresent("rbMobileFull", tr("Həmişə tam keyfiyyət", "Всегда полное качество", "Always full quality"))
        setTextIfPresent("rbMobileSave", tr("Mobil internetdə qənaət et", "Экономить на мобильном интернете", "Save data on mobile network"))

        // Floating panel
        setTextIfPresent("tvOverlayPermissionLabel", tr("«Digər pəncərələrin üzərində» icazəsi", "Разрешение «Поверх других окон»", "Display over other apps permission"))
        setTextIfPresent("swPanelLock", tr("Panelin ölçüsünü və yerini kilidlə", "Зафиксировать размер и место панели", "Lock panel size and position"))
        setTextIfPresent("tvPanelHelpLabel", tr("Paneldən necə istifadə etməli?", "Как пользоваться панелью?", "How to use the panel?"))
        setTextIfPresent(
            "tvPanelHint",
            tr(
                "Paneli yuxarı başlıqdan tutub sürüşdürün, ölçüsünü sağ aşağı küncdən dəyişin; başlığa uzun basmaq kilidi açır/bağlayır.",
                "Перетаскивайте панель за верхнюю шапку, меняйте размер за правый нижний уголок; долгое нажатие на шапку включает замок.",
                "Drag the panel by the top header, resize from the bottom-right corner; long-press the header to toggle lock."
            )
        )

        // Car switches
        setTextIfPresent("swAutoPlay", tr("Mühərrik işə düşəndə davam et", "Продолжать при запуске двигателя", "Resume when engine starts"))
        setTextIfPresent("swOpenOnBoot", tr("Və ekranda aç", "И открывать на экране", "And open on screen"))
        setTextIfPresent(
            "tvCarHint",
            tr(
                "Radio yalnız enerji sönərkən efirdə olubsa avtomatik bərpa olunur.",
                "Радио возвращается только если оно было в эфире в момент отключения питания.",
                "Radio resumes automatically only if it was playing when power turned off."
            )
        )

        // Navigator focus
        setTextIfPresent("rbNavDuck", tr("Səsi azalt", "Приглушать звук", "Duck volume"))
        setTextIfPresent("rbNavPause", tr("Fasiləyə qoy", "Ставить на паузу", "Pause playback"))
        setTextIfPresent("rbNavIgnore", tr("Nəzərə alma", "Игнорировать", "Ignore"))

        // Now playing & footer
        setTextIfPresent("tvNowMobileLabel", tr("Mobil internet", "Мобильный интернет", "Mobile data"))
        setTextIfPresent("tvAuthorRole", tr("Tərtibat", "Разработка", "Development"))
        setTextIfPresent(
            "tvPrivacyManifesto",
            tr(
                "REKLAMSIZ, İZLƏMƏSİZ, PULSUZ.",
                "БЕЗ РЕКЛАМЫ, БЕЗ СЛЕЖКИ, БЕСПЛАТНО.",
                "NO ADS, NO TRACKING, FREE."
            )
        )
    }

    private fun refreshWazeListenerStatusLabel() {
        val tv = tvWazeListenerStatus ?: return
        val enabled = WazeNotificationListener.isPermissionEnabled(this)
        tv.text = if (enabled) {
            tr("Waze bildirişləri: aktiv", "Уведомления Waze: доступ открыт", "Waze notifications: enabled")
        } else {
            tr("Waze bildirişləri: icazə tələb olunur", "Уведомления Waze: настроить доступ", "Waze notifications: grant access")
        }
        tv.setTextColor(if (enabled) Color.parseColor("#86EFAC") else Color.parseColor("#93C5FD"))
    }

    private fun ensureRoadNavigatorCardAttached() {
        val anchor = findViewById<View>(R.id.tvCarHint) ?: findViewById<View>(R.id.swOpenOnBoot) ?: return
        val parent = anchor.parent as? ViewGroup ?: return
        val existing = parent.findViewWithTag<View>("radioaz_road_navigator_card")
        if (prefs.deviceProfile == "phone") {
            existing?.visibility = View.GONE
            return
        }
        if (existing != null) {
            existing.visibility = View.VISIBLE
            refreshWazeListenerStatusLabel()
            return
        }

        val d = resources.displayMetrics.density
        val card = LinearLayout(this).apply {
            tag = "radioaz_road_navigator_card"
            orientation = LinearLayout.VERTICAL
            val padH = (14 * d).toInt()
            val padV = (12 * d).toInt()
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                cornerRadius = 14 * d
                setColor(Color.parseColor("#1A10B981"))
                setStroke((1.2f * d).toInt().coerceAtLeast(1), Color.parseColor("#6634D399"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (10 * d).toInt()
                bottomMargin = (6 * d).toInt()
            }
        }

        val swNav = MaterialSwitch(this).apply {
            text = tr(
                "Yol bələdçisi (Waze + sürətli marşrutlar)",
                "Дорожный штурман (Waze + быстрые маршруты)",
                "Road Navigator (Waze + quick routes)"
            )
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_primary))
            isChecked = prefs.roadNavigatorEnabled
            setOnCheckedChangeListener { _, isChecked ->
                prefs.roadNavigatorEnabled = isChecked
                Toast.makeText(
                    this@SettingsActivity,
                    if (isChecked) {
                        tr("Şтурman düyməsi əsas ekranda görünəcək", "Кнопка штурмана появится на главном экране", "Navigator button will appear on main screen")
                    } else {
                        tr("Şтурman söndürüldü", "Штурман отключён", "Navigator disabled")
                    },
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        val descTv = TextView(this).apply {
            text = tr(
                "Aktiv olduqda əsas ekranda bələdçi düyməsi yaranır: Waze məlumatını və ev/iş/bağ/trassa kimi sürətli marşrutları göstərir.",
                "При включении на главном экране появляется кнопка штурмана: показывает данные из Waze и быстрые кнопки маршрутов (Дом, Работа, Дача, Трасса).",
                "When enabled, adds a navigator button on the main screen with Waze status and quick route buttons."
            )
            textSize = 12.5f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_primary))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (4 * d).toInt()
            }
        }

        val wazeAccessRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (8 * d).toInt()
            }
            setPadding((10 * d).toInt(), (8 * d).toInt(), (10 * d).toInt(), (8 * d).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 10 * d
                setColor(Color.parseColor("#240F172A"))
                setStroke((1 * d).toInt().coerceAtLeast(1), Color.parseColor("#5560A5FA"))
            }
            setOnClickListener {
                try {
                    startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                } catch (_: Exception) {
                    Toast.makeText(
                        this@SettingsActivity,
                        tr(
                            "Sistem ayarlarında Bildiriş girişinə keçin",
                            "Откройте «Доступ к уведомлениям» в настройках Android",
                            "Open Notification Access in Android settings"
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        val statusTv = TextView(this).apply {
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        tvWazeListenerStatus = statusTv

        val openPermTv = TextView(this).apply {
            text = tr("Aç →", "Открыть →", "Open →")
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#60A5FA"))
        }

        wazeAccessRow.addView(statusTv)
        wazeAccessRow.addView(openPermTv)

        card.addView(swNav)
        card.addView(descTv)
        card.addView(wazeAccessRow)

        refreshWazeListenerStatusLabel()

        val insertIdx = (parent.indexOfChild(anchor) + 1).coerceIn(0, parent.childCount)
        parent.addView(card, insertIdx)
    }

    private fun buildUserGuideText(): String {
        return tr(
            "1. TELEMETRİYA VƏ GPS SƏFƏR\n" +
                "• Sürət və istiqamət: GPS əsasında cari sürət (2 km/s-dan yuxarı) və 8 istiqamət üzrə səmt göstərilir.\n" +
                "• Səfər sayğacları (Məsafə, Vaxt, Maks.): hərəkət zamanı avtomatik toplanır.\n" +
                "• Yeni gün: təqvim günü dəyişəndə səfər göstəriciləri avtomatik sıfırlanır.\n" +
                "• 10 dəqiqəlik fasilə qaydası: eyni gün ərzində fasilə 10 dəqiqəyə qədər olarsa sayğaclar davam edir; 10 dəqiqədən çox olarsa «Davam et / Sıfırla» pəncərəsi açılır.\n" +
                "• Əl ilə sıfırlama: GPS blokundakı «↺ Sıfırla» düyməsi ilə istənilən vaxt sıfırlamaq olar.\n\n" +
                "2. İNTERNET VƏ TRAFİK GÖSTƏRİCİLƏRİ\n" +
                "• Şəbəkə və yayım: aktiv şəbəkə (Wi-Fi / Mobil), axın vəziyyəti və cari bitreyt (kbit/s) göstərilir.\n" +
                "• Günlük və aylıq trafik: istifadə olunan meqabayt/giqabayt hesablanır; yanındakı kiçik «↺» nişanı və ya uzun basma ilə sıfırlanır.\n\n" +
                "3. SİYAHILAR VƏ FİLTRLƏMƏ\n" +
                "• «★ Seçil.» / «★ Seçilmişlər»: yalnız seçilmiş kanalları göstərir.\n" +
                "• «+ Əlavə» / «+ Əlavə kanallar»: əlavə kanalları siyahıya daxil edir.\n" +
                "• «Kanallar» / «Radiostansiyalar»: əsas siyahıya və standart rejimə qaytarır.\n" +
                "• «☆ Seçil.» və «Dəyişdir»: cari kanalı seçilmişlərə əlavə edir və siyahını redaktə etməyə imkan verir.\n\n" +
                "4. SƏS AYARLARI VƏ İDARƏETMƏ\n" +
                "• Avtobərabərləşdirmə (0–100%) və kanal səsi (50–150%): stansiyalar arasında səs fərqini azaldır.\n" +
                "• Ekvalayzer: Rock, Pop, Bass, Vocal profilləri və əl ilə tezlik tənzimləməsi.\n" +
                "• Mobil internet qənaəti: mobil şəbəkədə daha az trafik sərf edən axın seçir.\n" +
                "• Naviqator reaksiyası və avtobaşlatma: səsli göstəriş zamanı davranışı və mühərrik işə düşəndə bərpanı tənzimləyir.",
            "1. ТЕЛЕМЕТРИЯ И GPS-ПОЕЗДКА\n" +
                "• Скорость и курс: по GPS отображаются текущая скорость (от 2 км/ч) и направление по 8 румбам.\n" +
                "• Показатели поездки (Путь, Время, Макс.): накапливаются во время движения.\n" +
                "• Новый день: при наступлении нового календарного дня показатели поездки обнуляются автоматически.\n" +
                "• Пауза до/после 10 минут: при возвращении в тот же день до 10 минут счётчики продолжаются; если пауза больше 10 минут — появляется выбор «Продолжить / Обнулить».\n" +
                "• Ручной сброс: кнопка «↺ Сброс» в блоке GPS обнуляет поездку в любой момент.\n\n" +
                "2. ИНТЕРНЕТ И ТРАФИК\n" +
                "• Сеть и поток: показываются тип подключения (Wi-Fi / Мобильная), стабильность/буферизация и битрейт (кбит/с).\n" +
                "• Трафик за день и за месяц: ведётся учёт объёма данных; быстрый сброс выполняется по значку «↺» рядом с показателем или долгим нажатием.\n\n" +
                "3. ФИЛЬТРАЦИЯ И СПИСКИ СТАНЦИЙ\n" +
                "• «★ Избр.» / «★ Избранные»: оставляет только избранные каналы.\n" +
                "• «+ Доп.» / «+ Доп. каналы»: включает/выключает дополнительные каналы.\n" +
                "• «Радиостанции»: возвращает базовый список станций.\n" +
                "• «☆ В избр.» и «Изменить»: добавляют текущий канал в избранное и открывают редактор списка.\n\n" +
                "4. ЗВУКОВЫЕ НАСТРОЙКИ И ВОСПРОИЗВЕДЕНИЕ\n" +
                "• Автовыравнивание (0–100%) и громкость канала (50–150%): выравнивают уровень громкости между станциями.\n" +
                "• Эквалайзер: готовые пресеты (Rock, Pop, Bass, Vocal) и ручная регулировка полос.\n" +
                "• Экономия мобильного интернета: переключает на более экономичные потоки при работе от мобильной сети.\n" +
                "• Реакция на навигатор и автозапуск: настраивают приглушение/паузу при подсказках и возврат эфира при запуске авто.",
            "1. TELEMETRY & GPS TRIP\n" +
                "• Speed & course: displays live GPS speed (from 2 km/h) and 8-point compass heading.\n" +
                "• Trip counters (Dist, Time, Max): accumulate while moving.\n" +
                "• New day: trip counters reset automatically when a new calendar day starts.\n" +
                "• 10-minute pause rule: returning within 10 minutes on the same day continues counters; pauses over 10 minutes show 'Continue / Reset'.\n" +
                "• Manual reset: tap '↺ Reset' in the GPS block at any time.\n\n" +
                "2. INTERNET & TRAFFIC\n" +
                "• Network & stream: shows active connection (Wi-Fi / Mobile), stream stability/buffering, and bitrate (kbps).\n" +
                "• Daily & monthly traffic: tracks data usage; reset via the nearby '↺' icon or long press.\n\n" +
                "3. FILTERING & STATION LISTS\n" +
                "• '★ Favs' / '★ Favorites': shows only favorite stations.\n" +
                "• '+ Extra' / '+ Extra channels': toggles additional channels.\n" +
                "• 'Stations': returns to the base station list.\n" +
                "• '☆ Fav' and 'Edit': toggle favorite status for the current station and open the station editor.\n\n" +
                "4. SOUND SETTINGS & PLAYBACK\n" +
                "• Auto-leveling (0–100%) & per-station volume (50–150%): balance loudness across channels.\n" +
                "• Equalizer: Rock, Pop, Bass, Vocal presets plus manual band sliders.\n" +
                "• Mobile data saver: prefers lower-bandwidth streams on cellular data.\n" +
                "• Navigation focus & auto-resume: configure prompt ducking/pausing and playback resume on start."
        )
    }

    private fun showUserGuideDialog() {
        val guideText = buildUserGuideText()
        val scrollView = ScrollView(this).apply {
            val pad = (18 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        val tv = TextView(this).apply {
            text = guideText
            textSize = 14f
            setLineSpacing(0f, 1.25f)
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_primary))
        }
        scrollView.addView(tv)

        AlertDialog.Builder(this)
            .setTitle(tr("İstifadəçi təlimatı", "Инструкция пользователя", "User Guide"))
            .setView(scrollView)
            .setPositiveButton(tr("Bağla", "Закрыть", "Close"), null)
            .show()
    }

    private fun ensureUserGuideCardAttached() {
        val anchor = findViewById<View>(R.id.btnPanelHelp) ?: findViewById<View>(R.id.btnAuthorEmail) ?: return
        val parent = anchor.parent as? ViewGroup ?: return
        if (parent.findViewWithTag<View>("radioaz_user_guide_card") != null) return

        val d = resources.displayMetrics.density
        val card = LinearLayout(this).apply {
            tag = "radioaz_user_guide_card"
            orientation = LinearLayout.VERTICAL
            isClickable = true
            isFocusable = true
            val padH = (14 * d).toInt()
            val padV = (12 * d).toInt()
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                cornerRadius = 14 * d
                setColor(Color.parseColor("#1A3B82F6"))
                setStroke((1.2f * d).toInt().coerceAtLeast(1), Color.parseColor("#6660A5FA"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (10 * d).toInt()
                bottomMargin = (6 * d).toInt()
            }
            setOnClickListener { showUserGuideDialog() }
        }

        val titleTv = TextView(this).apply {
            text = tr(
                "📖 İstifadəçi təlimatı (GPS, trafik, filtrlər, səs)",
                "📖 Инструкция пользователя (GPS, трафик, фильтры, звук)",
                "📖 User Guide (GPS, traffic, filters, sound)"
            )
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#93C5FD"))
        }

        val subTv = TextView(this).apply {
            text = tr(
                "Telemetriya, 10 dəq fasilə qaydası, trafik sıfırlanması, siyahı filtrləri və səs ayarları haqqında ətraflı bələdçi.",
                "Подробное руководство по телеметрии GPS, правилу 10 минут, сбросу трафика, фильтрам каналов и настройкам звука.",
                "Detailed guide on GPS telemetry, 10-minute pause rule, traffic reset, station filters, and sound settings."
            )
            textSize = 12.5f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_primary))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (4 * d).toInt()
            }
        }

        card.addView(titleTv)
        card.addView(subTv)

        val insertIdx = (parent.indexOfChild(anchor) + 1).coerceIn(0, parent.childCount)
        parent.addView(card, insertIdx)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        prefs.applyLanguage()
        prefs.applyTheme()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        applyXmlLabelsByLanguage()
        ensureRoadNavigatorCardAttached()
        ensureUserGuideCardAttached()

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
            ensureRoadNavigatorCardAttached()
            val msg = if (prefs.deviceProfile == "phone") {
                tr("Rejim: Telefon", "Режим: Телефон", "Mode: Phone")
            } else {
                tr("Rejim: Avtomobil / Planşet", "Режим: Автомобиль / Планшет", "Mode: Car / Tablet")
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
        ensureRoadNavigatorCardAttached()
        refreshWazeListenerStatusLabel()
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
