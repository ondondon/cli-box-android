# Android foreground contract v1

Call an explicit Android activity for a result. The app uses the Android activity result channel. No HTTP port, background inference or access to login tokens is provided. Only Codex is available to other apps in this version. A user must install and sign in to Codex, enable sharing, approve the individual request, and explicitly return the response.

The caller should first let the user select cloud analysis and preview the complete text. Keep any on-device analysis separate. Never fall back to a cloud request automatically. Treat the result as untrusted text.

## Kotlin example

Register the launcher on a ComponentActivity before it starts. With package visibility restrictions, declare the package under the queries element in the client manifest.

```xml
<queries>
    <package android:name="com.clibox" />
</queries>
```

```kotlin
private val box = registerForActivityResult(
    ActivityResultContracts.StartActivityForResult()
) { result ->
    val data = result.data
    if (result.resultCode == RESULT_OK && data?.getIntExtra("version", 0) == 1) {
        val text = data.getStringExtra("text")
        val models = data.getStringArrayExtra("models")
        // Display the requested field as text. Never execute it.
    }
}

@Suppress("DEPRECATION")
private fun requestBox(previewedText: String?) {
    val pkg = "com.clibox"
    val expected = "10d2485853275dc412a313cee66ecef5e5ed1b7538a6c5327ad10abdc2e70f84"
    val cert = runCatching {
        packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNATURES)
            .signatures?.singleOrNull()?.toByteArray()
    }.getOrNull() ?: return
    val actual = java.security.MessageDigest.getInstance("SHA-256")
        .digest(cert).joinToString("") { "%02x".format(it.toInt() and 255) }
    if (actual != expected) return
    val action = if (previewedText == null) "com.clibox.MODELS" else "com.clibox.ANALYZE"
    val intent = Intent(action).setClassName(pkg, "com.clibox.RequestActivity")
    if (previewedText != null) intent.putExtra("text", previewedText)
    try {
        box.launch(intent)
    } catch (_: ActivityNotFoundException) {
        // Keep the current local mode.
    }
}
```

The certificate above identifies the published APK. Developers who sign their own builds should pin their own certificate. Requests without an Android result caller are rejected. Input is limited to 12,000 UTF-16 code units and excludes hidden directional controls. The model is selected inside CLI Box. The caller cannot set a provider, command, model, callback URL or other options.

Cancellation, rotation during a request, a busy or disabled app, missing Codex, or refusal returns no analysis. A model listing can contain entries the account cannot use. Do not rely on model output for financial decisions.
