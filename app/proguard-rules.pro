# Keep Credential Manager & Google ID Token Credential classes
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-keep class com.google.android.gms.auth.api.signin.** { *; }

# Keep Firebase Auth & Firestore
-keep class com.google.firebase.auth.** { *; }
-keep class com.google.firebase.firestore.** { *; }

# Keep UniLink Data Models
-keep class com.example.unilink.models.** { *; }
-keep class com.example.unilink.repository.** { *; }
