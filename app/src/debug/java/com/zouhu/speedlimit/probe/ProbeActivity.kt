package com.zouhu.speedlimit.probe

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.zouhu.speedlimit.BuildConfig
import com.zouhu.speedlimit.data.map.amap.AmapSdk

/** Minimal debug probe placeholder for the isolated AMap experimental build. */
class ProbeActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AmapSdk.initialize(this)
        setContentView(
            TextView(this).apply {
                text = "Velora AMap Probe\nappId=${BuildConfig.APPLICATION_ID}\namapReady=${AmapSdk.available}"
                setPadding(48, 96, 48, 48)
            },
        )
    }
}
