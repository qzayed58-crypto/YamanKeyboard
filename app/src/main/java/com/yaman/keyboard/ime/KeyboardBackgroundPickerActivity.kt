package com.yaman.keyboard.ime

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

/** Opens the system photo picker/document provider and persists a private copy for the keyboard. */
class KeyboardBackgroundPickerActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) launchImagePicker()
    }

    @Suppress("DEPRECATION")
    private fun launchImagePicker() {
        val pickerIntent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivityForResult(pickerIntent, REQUEST_PICK_IMAGE)
        } catch (_: Exception) {
            toast(message("تعذّر فتح معرض الصور.", "Could not open the photo picker."))
            finish()
        }
    }

    @Deprecated("The system document picker returns its result through this callback.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PICK_IMAGE) return
        if (resultCode == RESULT_OK) {
            val selectedImage = data?.data
            if (selectedImage == null) {
                toast(message("لم يتم اختيار صورة.", "No image was selected."))
            } else {
                val saved = runCatching { KeyboardBackgroundImageStore.copyFromUri(this, selectedImage) }.getOrNull()
                toast(
                    if (saved != null) message("تم حفظ صورة الخلفية على هذا الجهاز.", "Background photo saved on this device.")
                    else message("تعذّر حفظ الصورة. اختر صورة أصغر أو بصيغة مدعومة.", "Could not save that image. Choose a smaller or supported image."),
                )
            }
        }
        finish()
    }

    private fun message(arabic: String, english: String): String {
        val language = runCatching { KeyboardPreferences.read(this).appLanguage }.getOrDefault("system")
        val systemLanguage = resources.configuration.locales[0]?.language.orEmpty()
        return if (language == "ar" || (language == "system" && systemLanguage == "ar")) arabic else english
    }

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    }

    private companion object {
        const val REQUEST_PICK_IMAGE = 7412
    }
}
