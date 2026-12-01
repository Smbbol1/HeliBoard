package helium314.keyboard.latin.utils

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Resources
import android.graphics.Outline
import android.graphics.Rect
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ImageView
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.KeyboardElement
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.define.DebugFlags
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.setFloatingKeyboardEnabled
import helium314.keyboard.latin.settings.setFloatingSize

object FloatingKeyboardUtils {

    private val TAG = this::class.java.simpleName
    private val windowFrame = Rect()
    private var extraHeight = 0f
    private var isCompactFloating = false

    @JvmStatic
    fun setFloating(view: View?) {
        val lp = view?.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        view.getWindowVisibleDisplayFrame(windowFrame)
        // On Android 15+ (edge-to-edge) getWindowVisibleDisplayFrame includes the area behind the navbar, so we remove it here
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            val navBarBottom = ViewCompat.getRootWindowInsets(view)
                ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
            windowFrame.bottom -= navBarBottom
        }
        extraHeight = getSuggestionStripHeight(view) + getFloatingHandleHeight(view.resources)
        val (x, y) = readPosition(

            view.context,
            windowFrame.right - windowFrame.left - Settings.getValues().mFloatingWidth,
            windowFrame.bottom - windowFrame.top - extraHeight.toInt() - actualFloatingHeight
        )
        if (DebugFlags.DEBUG_ENABLED)
            Log.d(TAG, "place floating view at $x, $y, width ${Settings.getValues().mFloatingWidth}, height $actualFloatingHeight")
        ViewLayoutUtils.placeViewAt(view, x, y, Settings.getValues().mFloatingWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
        applyFloatingRoundedCorners(view, true)
                val showExitBtn = view.context.prefs().getBoolean(Defaults.KEY_FLOATING_EXIT_BUTTON, Defaults.PREF_FLOATING_EXIT_BUTTON)
        view.findViewById<ImageView>(R.id.exit_floating_handle)?.apply {
            isVisible = showExitBtn
            if (showExitBtn) {
                setImageDrawable(KeyboardIconsSet.instance.getNewDrawable(ToolbarKey.FLOATING.name, context))
                Settings.getValues().mColors.setColor(this, ColorType.TOOL_BAR_KEY)
                setOnClickListener {
                    AudioAndHapticFeedbackManager.getInstance()
                        .performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this, HapticEvent.KEY_PRESS)
                    KeyboardSwitcher.getInstance().exitFloatingMode()
                }
            }
        }

        view.findViewById<View>(R.id.keyboard_view_wrapper)?.isGone = shouldHideKeys || Settings.getInstance().readShowToolbarOnly()
        view.findViewById<ImageView>(R.id.toggle_keys_handle)?.apply {
            setImageResource(if (isCompactFloating) R.drawable.ic_dpad_down else R.drawable.ic_dpad_up)
            Settings.getValues().mColors.setColor(this, ColorType.TOOL_BAR_KEY)
            setOnClickListener {
                AudioAndHapticFeedbackManager.getInstance()
                    .performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this, HapticEvent.KEY_PRESS)
                isCompactFloating = !isCompactFloating
                setFloating(view)
                KeyboardSwitcher.getInstance().updateSoftInputWindowLayoutParameters()
            }
        }

        if (view.findViewById<View>(R.id.float_handle_container)?.isVisible == true)
            return
        view.findViewById<View>(R.id.float_handle_container)?.isVisible = true
        view.findViewById<ImageView>(R.id.drag_handle)?.setDragListener(view)
        view.findViewById<ImageView>(R.id.resize_handle)?.setResizeListener(lp)
        view.findViewById<View>(R.id.suggestions_strip_toolbar_key)?.setLongPressDragListener(view)
    }

    @JvmStatic

    fun disableFloating(view: View?) {
        val lp = view?.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        if (lp.width == ViewGroup.LayoutParams.MATCH_PARENT) return // not floating
        if (DebugFlags.DEBUG_ENABLED)
            Log.d(TAG, "disable floating view")
        lp.width = ViewGroup.LayoutParams.MATCH_PARENT
        lp.height = ViewGroup.LayoutParams.MATCH_PARENT
        lp.leftMargin = 0
        lp.topMargin = 0
        isCompactFloating = false
        view.findViewById<View>(R.id.keyboard_view_wrapper)?.isGone = Settings.getInstance().readShowToolbarOnly()
        view.findViewById<View>(R.id.float_handle_container)?.isGone = true
        view.findViewById<View>(R.id.suggestions_strip_toolbar_key)?.apply {
            setOnLongClickListener(null)
            setOnTouchListener(null)
        }
        applyFloatingRoundedCorners(view, false)
    }

    private fun applyFloatingRoundedCorners(view: View, rounded: Boolean) {
        val frame = view.findViewById<View>(R.id.main_keyboard_frame) ?: return
        if (rounded) {
            val radius = 16.dpToPx(view.resources).toFloat()
            frame.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(target: View, outline: Outline) {
                    outline.setRoundRect(0, 0, target.width, target.height, radius)
                }
            }
            frame.clipToOutline = true
        } else {
            frame.outlineProvider = ViewOutlineProvider.BACKGROUND
            frame.clipToOutline = false
        }
        frame.invalidateOutline()
    }

    @JvmStatic
    fun getFloatingHandleHeight(resources: Resources) = resources.getDimension(R.dimen.config_floating_handle_height)

    @JvmStatic
    fun readPosition(context: Context, maxX: Int, maxY: Int): Pair<Int, Int> {
        // got a crash report where max was < 0 -> probably some crap like visibleDisplayFrame size 0
        val maxX = maxX.coerceAtLeast(0)
        val maxY = maxY.coerceAtLeast(0)
        val width = context.resources.displayMetrics.widthPixels
                val x = context.prefs().getInt(Settings.PREF_FLOATING_POS_X_PREFIX + width, width / 2)
        val y = context.prefs().getInt(Settings.PREF_FLOATING_POS_Y_PREFIX + width, context.resources.displayMetrics.heightPixels / 2)
        if (context.prefs().getBoolean(Defaults.KEY_FLOATING_PERSISTENT_POS, Defaults.PREF_FLOATING_PERSISTENT_POS)) {
            if (maxX > 0 && maxY > 0) {
                return x.coerceIn(0, maxX) to y.coerceIn(0, maxY)
            }
            return x.coerceAtLeast(0) to y.coerceAtLeast(0)
        }
        if (x > maxX || y > maxY)
            savePosition(context, maxX, maxY)
        return x.coerceIn(0, maxX) to y.coerceIn(0, maxY)
    }


    private fun savePosition(context: Context, x: Int, y: Int) {
        val width = context.resources.displayMetrics.widthPixels
        context.prefs().edit {
            putInt(Settings.PREF_FLOATING_POS_X_PREFIX + width, x)
            putInt(Settings.PREF_FLOATING_POS_Y_PREFIX + width, y)
        }
    }

        private fun getSuggestionStripHeight(view: View): Int {
        val baseHeight = if (Settings.getValues().mToolbarMode == ToolbarMode.HIDDEN) 0
        else view.resources.getDimension(R.dimen.config_suggestions_strip_height).toInt()
        val dedicatedStrip = view.findViewById<View>(R.id.dedicated_suggestions_strip)
        val dedicatedHeight = if (dedicatedStrip != null && dedicatedStrip.isVisible) {
            val dp = view.context.prefs().getInt(
                Defaults.KEY_DEDICATED_SUGGESTIONS_ROW_HEIGHT,
                Defaults.PREF_DEDICATED_SUGGESTIONS_ROW_HEIGHT
            ).coerceIn(1, 60)
            dp.dpToPx(view.resources)
        } else {
            0
        }
        return baseHeight + dedicatedHeight
    }

    @SuppressLint("ClickableViewAccessibility")

    private fun View.setDragListener(view: View) {
        var startX = 0f
        var startY = 0f
        val lp = view.layoutParams as ViewGroup.MarginLayoutParams
        var positionX = lp.leftMargin.toFloat()
        var positionY = lp.topMargin.toFloat()
                setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    if (context.prefs().getBoolean(Defaults.KEY_FLOATING_PERSISTENT_POS, Defaults.PREF_FLOATING_PERSISTENT_POS)) {
                        positionX = lp.leftMargin.toFloat()
                        positionY = lp.topMargin.toFloat()
                    }
                    startX = event.rawX
                    startY = event.rawY
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startX
                    val dy = event.rawY - startY
                    startX = event.rawX
                    startY = event.rawY
                    val sv = Settings.getValues()
                    val availableWidth = windowFrame.right - windowFrame.left
                    val availableHeight = windowFrame.bottom - windowFrame.top
                    positionX = (positionX + dx).coerceIn(0f, (availableWidth - sv.mFloatingWidth).toFloat())
                    positionY = (positionY + dy).coerceIn(0f, availableHeight - extraHeight - actualFloatingHeight)
                    lp.leftMargin = positionX.toInt()
                    lp.topMargin = positionY.toInt()
                    savePosition(context, lp.leftMargin, lp.topMargin)
                    view.layoutParams = lp // to update immediately
                    true
                }
                else -> false
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun View.setResizeListener(lp: ViewGroup.MarginLayoutParams) {
        var startX = 0f
        var startY = 0f
        val scale = 3 / context.resources.displayMetrics.density
        setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startX
                    val dy = event.rawY - startY
                    startX = event.rawX
                    startY = event.rawY
                    val availableWidth = windowFrame.right - windowFrame.left
                    val availableHeight = windowFrame.bottom - windowFrame.top
                    val maxWidth = (availableWidth * 0.9f).toInt()
                    val maxHeight = (availableHeight * 0.9f).toInt()
                    // min size should be independent of orientation
                    val minWidth = (minOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels) * 0.2)
                        .toInt().coerceAtLeast(200)
                    val minHeight = (minWidth * 0.75).toInt()
                    // avoid setting window outside windowFrame, view behaves strange otherwise
                    val newWidth = (Settings.getValues().mFloatingWidth + dx / scale).toInt()
                        .coerceIn(minWidth, maxWidth)
                        .coerceAtMost(availableWidth - lp.leftMargin)
                    val newHeight = (actualFloatingHeight + dy / scale).toInt()
                        .coerceIn(minHeight, maxHeight)
                        .coerceAtMost(availableHeight - extraHeight.toInt() - lp.topMargin)
                    setFloatingSize(context, newWidth, newHeight)
                    KeyboardSwitcher.getInstance().reloadKeyboard()
                    // updating window is done in updateFloating, called by reloadKeyboard
                    true
                }
                else -> false
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun View.setLongPressDragListener(view: View) {
        val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        var startX = 0f
        var startY = 0f
        var positionX = 0f
        var positionY = 0f
        var isDragging = false

        isLongClickable = true
        setOnLongClickListener {
            if (!Settings.getValues().mIsFloatingKeyboard) return@setOnLongClickListener false
            AudioAndHapticFeedbackManager.getInstance()
                .performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this, HapticEvent.KEY_LONG_PRESS)
            isDragging = true
            parent?.requestDisallowInterceptTouchEvent(true)
            true
        }
        setOnTouchListener { _, event ->
            if (!Settings.getValues().mIsFloatingKeyboard) return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    isDragging = false
                    startX = event.rawX
                    startY = event.rawY
                    positionX = lp.leftMargin.toFloat()
                    positionY = lp.topMargin.toFloat()
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!isDragging) return@setOnTouchListener false
                    val dx = event.rawX - startX
                    val dy = event.rawY - startY
                    startX = event.rawX
                    startY = event.rawY
                    val sv = Settings.getValues()
                    val availableWidth = windowFrame.right - windowFrame.left
                    val availableHeight = windowFrame.bottom - windowFrame.top
                    positionX = (positionX + dx).coerceIn(0f, (availableWidth - sv.mFloatingWidth).toFloat())
                    positionY = (positionY + dy).coerceIn(0f, availableHeight - extraHeight - actualFloatingHeight)
                    lp.leftMargin = positionX.toInt()
                    lp.topMargin = positionY.toInt()
                    savePosition(context, lp.leftMargin, lp.topMargin)
                    view.layoutParams = lp
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val wasDragging = isDragging
                    isDragging = false
                    wasDragging
                }
                else -> false
            }
        }
    }

    private val isDpadShown get() = KeyboardSwitcher.getInstance().keyboard?.mId?.element == KeyboardElement.DPAD
    private val shouldHideKeys get() = isCompactFloating && !isDpadShown

    // mFloatingHeight does not consider whether everything or only the toolbar is shown
    private val actualFloatingHeight get() = if (shouldHideKeys || Settings.getInstance().readShowToolbarOnly()) 0 else Settings.getValues().mFloatingHeight
}
