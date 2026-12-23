package com.kua.miguel.mobdeve.s11.argamosakuamp.activities

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.google.firebase.auth.FirebaseAuth
import com.kua.miguel.mobdeve.s11.argamosakuamp.databinding.ActivityLoginBinding

class LoginActivity : ComponentActivity() {

    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
    private lateinit var viewBinding: ActivityLoginBinding
    private var isPasswordVisible = false

    private val authStateListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val user = firebaseAuth.currentUser
        if (user != null) {
            // User is signed in
            navigateToListActivity()
        } else {
            // User is signed out
            // No action needed here as we're showing the login screen
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        viewBinding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(viewBinding.root)

//        Log.d("MainActivity", "Binding initialized: ${viewBinding != null}")

        viewBinding.tvSignUpLink.setOnClickListener {
//            Log.d("MainActivity", "Sign Up link clicked")
            navigateToSignUpActivity()
        }

        viewBinding.btnLogin.setOnClickListener {
            loginUser(viewBinding.etEmail.text.toString(), viewBinding.etPassword.text.toString())
        }

        viewBinding.tvShowPassword.setOnClickListener {
            togglePasswordVisibility()
        }
    }

    override fun onStart() {
        super.onStart()

        val sharedPreferences = getSharedPreferences("MyAppPrefs", MODE_PRIVATE)
        val rememberMe = sharedPreferences.getBoolean("RememberMe", false)

        // Check if the user is currently signed in
        val currentUser = auth.currentUser
        if (currentUser != null && rememberMe) {
            // User is signed in and "Remember Me" is checked
            navigateToListActivity()
        } else if (currentUser != null && !rememberMe) {
            // User is signed in but "Remember Me" is not checked
            auth.signOut()
        }
    }


    override fun onStop() {
        super.onStop()
        auth.removeAuthStateListener(authStateListener)
    }

    private fun navigateToSignUpActivity() {
        val intent = Intent(this, SignUpActivity::class.java)
        startActivity(intent)
    }

    private fun navigateToListActivity() {
        val intent = Intent(this, ListActivity::class.java)
        startActivity(intent)
        finish()
    }

    private fun loginUser(email: String, password: String) {
        // Firebase throws when either one is empty
        if (email.isBlank() || password.isEmpty()) {
            Toast.makeText(this, "Enter your email and password", Toast.LENGTH_SHORT).show()
            return
        }
        auth.signInWithEmailAndPassword(email, password)
            .addOnCompleteListener(this) { task ->
                if (task.isSuccessful) {
                    Toast.makeText(this, "Login successful", Toast.LENGTH_SHORT).show()
                    val rememberMe = viewBinding.cbRememberMe.isChecked

                    // Save the "Remember Me" status
                    val sharedPreferences = getSharedPreferences("MyAppPrefs", MODE_PRIVATE)
                    val editor = sharedPreferences.edit()
                    editor.putBoolean("RememberMe", rememberMe)
                    editor.apply()

                    navigateToListActivity()
                } else {
                    // Never say which part was wrong, or whether the account exists
                    val message = when (task.exception) {
                        is com.google.firebase.FirebaseNetworkException -> "No connection. Try again when you are online."
                        is com.google.firebase.FirebaseTooManyRequestsException -> "Too many tries. Wait a few minutes."
                        else -> "That email and password don't match."
                    }
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                }
            }
    }

    private fun togglePasswordVisibility() {
        if (isPasswordVisible) {
            viewBinding.etPassword.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            viewBinding.tvShowPassword.text = "Show"
        } else {
            viewBinding.etPassword.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            viewBinding.tvShowPassword.text = "Hide"
        }
        viewBinding.etPassword.setSelection(viewBinding.etPassword.text.length)
        isPasswordVisible = !isPasswordVisible
    }

}