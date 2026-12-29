package com.example.unilink.activities

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.lifecycle.lifecycleScope
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Scale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.unilink.R
import com.example.unilink.databinding.ActivityImageEditorBinding
import com.example.unilink.utils.FilterType
import com.example.unilink.utils.HapticUtils
import com.example.unilink.utils.ImageEditorUtils
import com.example.unilink.utils.ThemeUtils
import com.google.android.material.chip.Chip

class ImageEditorActivity : AppCompatActivity() {

    private lateinit var binding: ActivityImageEditorBinding
    private var sourceBitmap: Bitmap? = null
    private var saving = false

    private var currentFilter: FilterType = FilterType.ORIGINAL
    private var currentBrightness: Float = 0f
    private var currentContrast: Float = 1f
    private var currentSaturation: Float = 1f
    private var currentRotation: Float = 0f
    private var isFlipped: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeUtils.applyTheme(this)
        super.onCreate(savedInstanceState)
        binding = ActivityImageEditorBinding.inflate(layoutInflater)
        setContentView(binding.root)
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                androidx.core.view.WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        binding.ivPreviewSurface.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateMatrix() }
        currentRotation = savedInstanceState?.getFloat("rotation") ?: 0f
        isFlipped = savedInstanceState?.getBoolean("flip") ?: false
        currentFilter = FilterType.entries.getOrNull(savedInstanceState?.getInt("filter") ?: 0) ?: FilterType.ORIGINAL

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        val imageUriString = intent.getStringExtra("imageUri")
        if (!imageUriString.isNullOrEmpty()) {
            loadSourceBitmap(Uri.parse(imageUriString))
        } else {
            Toast.makeText(this, "No image found to edit", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        setupFilterChips()
        setupSliders()
        setupQuickTools()

        binding.btnSaveEditedPhoto.setOnClickListener {
            saveAndReturn()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putFloat("rotation", currentRotation)
        outState.putBoolean("flip", isFlipped)
        outState.putInt("filter", currentFilter.ordinal)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        currentBrightness = binding.sliderBrightness.value
        currentContrast = binding.sliderContrast.value / 100f
        currentSaturation = binding.sliderSaturation.value / 100f
        binding.tvBrightnessValue.text = currentBrightness.toInt().toString()
        binding.tvContrastValue.text = String.format("%.1f", currentContrast)
        binding.tvSaturationValue.text = String.format("%.1f", currentSaturation)
        applyCurrentTransformations()
    }

    private fun loadSourceBitmap(uri: Uri) {
        binding.btnSaveEditedPhoto.isEnabled = false
        binding.btnSaveEditedPhoto.text = "Loading…"
        lifecycleScope.launch {
            val request = ImageRequest.Builder(this@ImageEditorActivity)
                .data(uri).size(1920, 1920).scale(Scale.FIT)
                .precision(coil.size.Precision.EXACT).allowHardware(false)
                .memoryCachePolicy(coil.request.CachePolicy.DISABLED)
                .build()
            val bitmap = (imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap
            if (isFinishing || isDestroyed) return@launch
            if (bitmap == null) {
                Toast.makeText(this@ImageEditorActivity, "Unable to open this photo. Try another image.", Toast.LENGTH_LONG).show()
                finish()
                return@launch
            }
            sourceBitmap = bitmap
            binding.ivPreviewSurface.setImageBitmap(bitmap)
            applyCurrentTransformations()
            binding.btnSaveEditedPhoto.isEnabled = true
            binding.btnSaveEditedPhoto.text = "Apply"
        }
    }

    private fun setupFilterChips() {
        binding.llFilterChipsContainer.removeAllViews()
        FilterType.entries.forEach { filter ->
            val chip = Chip(this).apply {
                text = filter.displayName
                isCheckable = true
                isChecked = (filter == currentFilter)
                chipBackgroundColor = android.content.res.ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(0xFF6D28D9.toInt(), 0xFF1E293B.toInt())
                )
                setTextColor(android.graphics.Color.WHITE)
                setOnClickListener {
                    HapticUtils.playSelection(it)
                    currentFilter = filter
                    updateChipSelection()
                    applyCurrentTransformations()
                }
            }
            binding.llFilterChipsContainer.addView(chip)
        }
    }

    private fun updateChipSelection() {
        for (i in 0 until binding.llFilterChipsContainer.childCount) {
            val chip = binding.llFilterChipsContainer.getChildAt(i) as? Chip
            if (chip != null) {
                val filter = FilterType.entries.getOrNull(i)
                chip.isChecked = (filter == currentFilter)
            }
        }
    }

    private fun setupSliders() {
        binding.sliderBrightness.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                currentBrightness = value
                binding.tvBrightnessValue.text = value.toInt().toString()
                applyCurrentTransformations()
            }
        }

        binding.sliderContrast.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                currentContrast = value / 100f
                binding.tvContrastValue.text = String.format("%.1f", currentContrast)
                applyCurrentTransformations()
            }
        }

        binding.sliderSaturation.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                currentSaturation = value / 100f
                binding.tvSaturationValue.text = String.format("%.1f", currentSaturation)
                applyCurrentTransformations()
            }
        }
    }

    private fun setupQuickTools() {
        binding.btnRotate.setOnClickListener {
            HapticUtils.playSelection(it)
            currentRotation = (currentRotation + 90f) % 360f
            applyCurrentTransformations()
        }

        binding.btnFlip.setOnClickListener {
            HapticUtils.playSelection(it)
            isFlipped = !isFlipped
            applyCurrentTransformations()
        }

        binding.btnResetFilters.setOnClickListener {
            HapticUtils.playHeavy(it)
            currentFilter = FilterType.ORIGINAL
            currentBrightness = 0f
            currentContrast = 1f
            currentSaturation = 1f
            currentRotation = 0f
            isFlipped = false

            binding.sliderBrightness.value = 0f
            binding.sliderContrast.value = 100f
            binding.sliderSaturation.value = 100f
            binding.tvBrightnessValue.text = "0"
            binding.tvContrastValue.text = "1.0"
            binding.tvSaturationValue.text = "1.0"

            updateChipSelection()
            applyCurrentTransformations()
        }
    }

    private fun updateMatrix() {
        val view = binding.ivPreviewSurface
        val drawable = view.drawable ?: return
        if (view.width == 0 || view.height == 0) return
        view.imageMatrix = ImageEditorUtils.transform(drawable.intrinsicWidth, drawable.intrinsicHeight,
            view.width, view.height, currentRotation, isFlipped)
    }

    private fun selectedColors() = ImageEditorUtils.colorFilter(
        currentFilter, currentBrightness, currentContrast, currentSaturation
    )

    private fun applyCurrentTransformations() {
        binding.ivPreviewSurface.colorFilter = selectedColors()
        updateMatrix()
    }

    private fun saveAndReturn() {
        val bitmap = sourceBitmap ?: return
        if (saving) return
        saving = true
        binding.btnSaveEditedPhoto.isEnabled = false
        binding.btnSaveEditedPhoto.text = "Saving…"
        binding.editControls.visibility = android.view.View.INVISIBLE
        val colors = selectedColors()
        val rotation = currentRotation
        val flip = isFlipped
        lifecycleScope.launch {
            try {
                val uri = withContext(Dispatchers.IO) {
                    ImageEditorUtils.export(applicationContext, bitmap, colors, rotation, flip)
                }
                if (isFinishing || isDestroyed) return@launch
                setResult(RESULT_OK, Intent().apply {
                    data = uri
                    putExtra("editedImageUri", uri.toString())
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                })
                finish()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                saving = false
                binding.editControls.visibility = android.view.View.VISIBLE
                binding.btnSaveEditedPhoto.isEnabled = true
                binding.btnSaveEditedPhoto.text = "Apply"
                Toast.makeText(this@ImageEditorActivity, "Couldn’t save the photo. Check storage and retry.", Toast.LENGTH_LONG).show()
            }
        }
    }
}
