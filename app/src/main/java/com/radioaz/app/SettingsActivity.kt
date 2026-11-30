package com.radioaz.app

import android.os.Bundle
import android.widget.RadioGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.materialswitch.MaterialSwitch

class SettingsActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        prefs.applyTheme()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        val btnClose = findViewById<TextView>(R.id.btnCloseSettings)
        val rgTheme = findViewById<RadioGroup>(R.id.rgTheme)
        val rgLang = findViewById<RadioGroup>(R.id.rgLanguage)
        val rgNav = findViewById<RadioGroup>(R.id.rgNavFocus)
        val swAutoPlay = findViewById<MaterialSwitch>(R.id.swAutoPlay)
        val swOpenOnBoot = findViewById<MaterialSwitch>(R.id.swOpenOnBoot)
        val tvNowStation = findViewById<TextView>(R.id.tvNowStation)
        val tvNowBitrate = findViewById<TextView>(R.id.tvNowBitrate)
        val tvNowTraffic = findViewById<TextView>(R.id.tvNowTraffic)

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
            }
        }

        // Car switches
        swAutoPlay.isChecked = prefs.autoPlayOnStart
        swAutoPlay.setOnCheckedChangeListener { _, isChecked ->
            prefs.autoPlayOnStart = isChecked
        }

        swOpenOnBoot.isChecked = prefs.openOnBoot
        swOpenOnBoot.setOnCheckedChangeListener { _, isChecked ->
            prefs.openOnBoot = isChecked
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

        btnClose.setOnClickListener { finish() }
    }
}
