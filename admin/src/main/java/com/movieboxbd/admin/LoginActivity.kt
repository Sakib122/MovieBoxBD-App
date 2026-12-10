package com.movieboxbd.admin

import android.content.Intent
import android.os.Bundle
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/**
 * 🔐 লগইন (v6.0) — ওয়েবসাইটের /admin প্যানেলের সেম পাসওয়ার্ড:
 * পাসওয়ার্ড দিলেই ঢোকা যায় (সার্ভারের সাথে একই টোকেন-হিসাব — web/stats_routes.py)।
 * সার্ভার-লিঙ্কও বদলানো যায় (আগে-ভরা থাকে)।
 */
class LoginActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)
        ACfg.load(this)

        val inpPw = findViewById<EditText>(R.id.inpPw)
        val inpServer = findViewById<EditText>(R.id.inpServer)
        inpServer.setText(ACfg.server)

        findViewById<TextView>(R.id.btnLogin).setOnClickListener {
            val pw = inpPw.text?.toString()?.trim().orEmpty()
            val srv = inpServer.text?.toString()?.trim().orEmpty()
            if (pw.isBlank()) {
                Toast.makeText(this, "পাসওয়ার্ড লিখুন", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (srv.isBlank() || !srv.startsWith("http")) {
                Toast.makeText(this, "সার্ভার-লিঙ্ক ঠিক নেই", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            Toast.makeText(this, "লগইন হচ্ছে…", Toast.LENGTH_SHORT).show()
            /* 🔐 সার্ভারের সাথে একই টোকেন-হিসাব → সরাসরি যাচাই */
            val testToken = ACfg.computeToken(pw)
            Thread {
                val prev = ACfg.token
                ACfg.save(this, srv, pw)
                val ok = AdminApi.verify()
                if (!ok) {
                    ACfg.token = prev
                    runOnUiThread {
                        Toast.makeText(
                            this, "লগইন হয়নি — পাসওয়ার্ড/সার্ভার চেক করুন",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                } else {
                    runOnUiThread {
                        Toast.makeText(this, "স্বাগতম, অ্যাডমিন! 🎬", Toast.LENGTH_SHORT).show()
                        startActivity(Intent(this, MainActivity::class.java))
                        finish()
                    }
                }
            }.start()
        }
    }
}
