package com.namangulati.studenthub

import android.annotation.SuppressLint
import android.content.ContentValues.TAG
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.*
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialException
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.material.button.MaterialButton
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.messaging.FirebaseMessaging
import com.namangulati.studenthub.controllers.OnlineOfflineStatus
import com.namangulati.studenthub.models.UserDetailsModel
import com.namangulati.studenthub.userPages.Dashboard
import com.namangulati.studenthub.userPages.Details_Page
import com.namangulati.studenthub.utils.FirebaseLoginAuth
import com.namangulati.studenthub.utils.FirebaseUserDatabaseUtils
import com.namangulati.studenthub.utils.PermissionsUtils.reqNotificationPermission
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var etEmail: EditText
    private lateinit var etPassword: EditText
    private lateinit var btnContinue: MaterialButton

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    @SuppressLint("SuspiciousIndentation")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        reqNotificationPermission(this)

        val splashScreen = installSplashScreen()
        var isLoading = true
        splashScreen.setKeepOnScreenCondition { isLoading }

        setContentView(R.layout.activity_main)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val progressBar = findViewById<ProgressBar>(R.id.progressBar)

        // Firebase Messaging Token
        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            if (task.isSuccessful) {
                val token = task.result
                val currentUserUid = FirebaseAuth.getInstance().currentUser?.uid
                if (currentUserUid != null) {
                    FirebaseFirestore.getInstance()
                        .collection("userTokens")
                        .document(currentUserUid)
                        .set(mapOf("token" to token))
                }
            }
        }

        FirebaseMessaging.getInstance().subscribeToTopic("all")

        auth = Firebase.auth
        val currentUser = auth.currentUser

        // 🔥 AUTO LOGIN FLOW
        if (currentUser != null) {
            val uid = currentUser.uid

            FirebaseUserDatabaseUtils.loadUserByUid(this, uid) { user ->

                (application as OnlineOfflineStatus).startPresenceListener()

                if (user != null) {
                    val userDetails = UserDetailsModel(
                        user.name ?: "",
                        currentUser.email ?: "",
                        user.mobile ?: "",
                        user.photo ?: "",
                        user.uid,
                        user.groups ?: arrayListOf()
                    )

                    if (user.mobile?.length != 10) {
                        val intent = Intent(this, Details_Page::class.java)
                        intent.putExtra("EXTRA_USER_DETAILS", userDetails)
                        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        startActivity(intent)
                        finish()
                    } else {
                        val intent = Intent(this, Dashboard::class.java)
                        intent.putExtra("EXTRA_USER_DETAILS", userDetails)
                        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        startActivity(intent)
                        finish()
                    }

                } else {
                    val userDetails = UserDetailsModel("", "", "", "", uid, arrayListOf())

                    val intent = Intent(this, Details_Page::class.java)
                    intent.putExtra("EXTRA_USER_DETAILS", userDetails)
                    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    startActivity(intent)
                    finish()
                }
            }

        } else {
            Handler(Looper.getMainLooper()).postDelayed({
                isLoading = false
            }, 2000)

            findViewById<LinearLayout>(R.id.main).visibility = View.VISIBLE
        }

        // 🔐 LOGIN UI
        etEmail = findViewById(R.id.etEmail)
        etPassword = findViewById(R.id.etPassword)
        btnContinue = findViewById(R.id.cont)

        btnContinue.setOnClickListener {
            progressBar.visibility = View.VISIBLE

            val emailText = etEmail.text.toString().trim()
            val iiitlPattern = Regex("^[A-Za-z0-9._%+-]+@iiitl\\.ac\\.in$", RegexOption.IGNORE_CASE)

            if (!iiitlPattern.matches(emailText)) {
                progressBar.visibility = View.GONE
                Toast.makeText(this, getString(R.string.error_invalid_email), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (etPassword.text.toString().length < 8) {
                progressBar.visibility = View.GONE
                Toast.makeText(this, getString(R.string.error_password), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            FirebaseLoginAuth.checkIfUserExists(this, emailText, etPassword.text.toString())
            progressBar.visibility = View.GONE
        }

        // 🔁 FORGOT PASSWORD
        findViewById<TextView>(R.id.tvForgotPassword).setOnClickListener {
            val emailText = etEmail.text.toString().trim()
            val iiitlPattern = Regex("^[A-Za-z0-9._%+-]+@iiitl\\.ac\\.in$", RegexOption.IGNORE_CASE)

            if (!iiitlPattern.matches(emailText)) {
                Toast.makeText(this, getString(R.string.error_invalid_email), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            auth.sendPasswordResetEmail(emailText)
                .addOnSuccessListener {
                    Toast.makeText(this, getString(R.string.password_reset), Toast.LENGTH_LONG).show()
                }
                .addOnFailureListener { e ->
                    Toast.makeText(this, getString(R.string.failed_message, e.message), Toast.LENGTH_LONG).show()
                }
        }

        // 🔐 GOOGLE SIGN-IN
        val logoGoogle = findViewById<ImageView>(R.id.logo)

        Glide.with(this)
            .load("https://upload.wikimedia.org/wikipedia/commons/thumb/3/3c/Google_Favicon_2025.svg/250px-Google_Favicon_2025.svg.png")
            .circleCrop()
            .into(logoGoogle)

        logoGoogle.setOnClickListener {

            val googleIdOption = GetGoogleIdOption.Builder()
                .setServerClientId(getString(R.string.default_web_client_id))
                .setFilterByAuthorizedAccounts(false)
                .build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val credentialManager = CredentialManager.create(this)

            lifecycleScope.launch {
                progressBar.visibility = View.VISIBLE
                try {
                    val credential = credentialManager.getCredential(this@MainActivity, request)
                    FirebaseLoginAuth.handleSignIn(this@MainActivity, credential)
                } catch (e: GetCredentialException) {
                    Log.e(TAG, "Google sign-in failed", e)
                    Toast.makeText(this@MainActivity, e.message, Toast.LENGTH_SHORT).show()
                } finally {
                    progressBar.visibility = View.GONE
                }
            }
        }
    }
}