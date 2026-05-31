package com.iconblack.template

import android.app.Activity
import android.os.Bundle
import android.widget.Toast

class DummyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Toast.makeText(this, "Black Gradient Icon Pack Applied! Use your launcher settings to select it.", Toast.LENGTH_LONG).show()
        finish()
    }
}
