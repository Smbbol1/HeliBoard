package helium314.keyboard.latin.utils

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Resources
import android.graphics.Outline
import android.graphics.Rect
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.KeyboardLayoutSet
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.setFloatingKeyboardEnabled
import helium314.keyboard.latin.settings.setFloatingSize

object FloatingKeyboardUtils {

    private val windowFrame = Rect()
    private var compactMode = false
    private var verticalMode = false
    private var hasCenteredThisSession = false

    @JvmField
    var isInteractingFloating = false

    @JvmStatic
    var isFloatingPinned = false
        private set

    @JvmStatic
    fun isNumberRowOnlyMode(): Boolean = Settings.getValues().mIsFloatingKeyboard && compactMode

    @JvmStatic
    fun isVerticalMode(): Boolean = Settings.getValues().mIsFloatingKeyboard && verticalMode

    @JvmStatic
    fun getVerticalWidth(resources: Resources): Int =
        (resources.displayMetrics.widthPixels * 0.42f).toInt().coerceAtLeast((150 * resources.displayMetrics.density).toInt())

    @JvmStatic
    fun setFloatingActiveFocus(view: View?, active: Boolean) {
        val frame = view?.rootView?.findViewById<View>(R.id.main_keyboard_frame) ?: return
        frame.alpha = if (isFloatingPinned && Settings.getValues().mIsFloatingKeyboard && !active) 0.55f else 1.0f
    }

    @JvmStatic
    fun readPosition(context: Context, defaultX: Int, defaultY: Int): Pair<Int, Int> {
        val prefs = DeviceProtectedUtils.getSharedPreferences(context)
        return prefs.getInt(PREF_FLOATING_X, defaultX) to prefs.getInt(PREF_FLOATING_Y, defaultY)
    }

    private fun savePosition(context: Context, x: Int, y: Int) {
        DeviceProtectedUtils.getSharedPreferences(context).edit {
            putInt(PREF_FLOATING_X, x)
            putInt(PREF_FLOATING_Y, y)
        }
    }

    @JvmStatic
    fun disableFloating(view: View?) {
        hasCenteredThisSession = false
        isInteractingFloating = false
        compactMode = false
        verticalMode = false
        val root = view?.rootView ?: return
        val frame = root.findViewById<View>(R.id.main_keyboard_frame) ?: return
        frame.alpha = 1.0f
        frame.clipToOutline = false
        frame.outlineProvider = ViewOutlineProvider.BACKGROUND
        frame.findViewById<View>(R.id.float_handle_container)?.isGone = true
        frame.findViewById<View>(R.id.vertical_float_dock)?.isGone = true
        frame.findViewById<View>(R.id.keyboard_view_wrapper)?.isVisible = true
        frame.findViewById<View>(R.id.strip_container)?.isVisible = true
        val lp = frame.layoutParams as? FrameLayout.LayoutParams ?: return
        lp.gravity = Gravity.BOTTOM
        lp.width = ViewGroup.LayoutParams.MATCH_PARENT
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
        lp.setMargins(0, 0, 0, 0)
        frame.layoutParams = lp
    }

    @JvmStatic
    @SuppressLint("ClickableViewAccessibility")
    fun setFloating(view: View?) {
        if (isInteractingFloating) return
        val root = view?.rootView ?: return
        val frame = root.findViewById<View>(R.id.main_keyboard_frame) ?: return
        val lp = frame.layoutParams as? FrameLayout.LayoutParams ?: return
        val context = frame.context
        val sv = Settings.getValues()

        root.getWindowVisibleDisplayFrame(windowFrame)
        val navBottom = ViewCompat.getRootWindowInsets(root)
            ?.getInsets(WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.systemGestures())?.bottom ?: 0

        val availW = windowFrame.width().coerceAtLeast(300)
        val availH = (windowFrame.height() - navBottom).coerceAtLeast(300)
        val density = frame.resources.displayMetrics.density

        val bar = frame.findViewById<View>(R.id.float_handle_container)
        val dock = frame.findViewById<View>(R.id.vertical_float_dock)
        val kbWrapper = frame.findViewById<View>(R.id.keyboard_view_wrapper)
        val strip = frame.findViewById<View>(R.id.strip_container)

        bar?.isVisible = !verticalMode
        dock?.isVisible = verticalMode
        kbWrapper?.isVisible = !verticalMode
        strip?.isVisible = !verticalMode && !compactMode

        val handleH = frame.resources.getDimensionPixelSize(R.dimen.config_floating_handle_height)
        val stripH = if (strip?.isVisible == true) frame.resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_height) else 0
        val extraH = if (verticalMode) 0 else (handleH + stripH)

        val minW = (180 * density).toInt()
        val maxW = (availW * 0.95f).toInt().coerceAtLeast(minW)
        val targetW = if (verticalMode) getVerticalWidth(frame.resources) else sv.mFloatingWidth.coerceIn(minW, maxW)

        val minBodyH = (if (compactMode) 48 * density else 140 * density).toInt()
        val maxBodyH = (availH - extraH).coerceAtLeast(minBodyH)
        val targetBodyH = if (compactMode) minBodyH else sv.mFloatingHeight.coerceIn(minBodyH, maxBodyH)
        val totalH = (targetBodyH + extraH).coerceAtMost(availH)

        val maxX = (availW - targetW).coerceAtLeast(0)
        val maxY = (availH - totalH).coerceAtLeast(0)

        val (x, y) = if (!hasCenteredThisSession) {
            hasCenteredThisSession = true
            val cx = maxX / 2
            val cy = maxY / 2
            savePosition(context, cx, cy)
            cx to cy
        } else {
            val (sx, sy) = readPosition(context, maxX / 2, maxY / 2)
            sx.coerceIn(0, maxX) to sy.coerceIn(0, maxY)
        }

        lp.gravity = Gravity.TOP or Gravity.START
        lp.width = targetW
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
        lp.setMargins(x, y, 0, 0)
        frame.layoutParams = lp

        val radius = 14f * density
        frame.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, radius)
            }
        }
        frame.clipToOutline = true
        sv.mColors.setColor(frame, ColorType.MAIN_BACKGROUND)
        setFloatingActiveFocus(frame, true)

        setupControls(frame, lp, availW, availH, extraH, minW, maxW, minBodyH, maxBodyH)
    }

    @JvmStatic
    @SuppressLint("ClickableViewAccessibility")
    fun setFloating(view: View?) {
        if (isInteractingFloating) return
        val root = view?.rootView ?: return
        val frame = root.findViewById<View>(R.id.main_keyboard_frame) ?: return
        val lp = frame.layoutParams as? FrameLayout.LayoutParams ?: return
        val context = frame.context
        val sv = Settings.getValues()

        root.getWindowVisibleDisplayFrame(windowFrame)
        val navBottom = ViewCompat.getRootWindowInsets(root)
            ?.getInsets(WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.systemGestures())?.bottom ?: 0

        val availW = windowFrame.width().coerceAtLeast(300)
        val availH = (windowFrame.height() - navBottom).coerceAtLeast(300)
        val density = frame.resources.displayMetrics.density

        val bar = frame.findViewById<View>(R.id.float_handle_container)
        val dock = frame.findViewById<View>(R.id.vertical_float_dock)
        val kbWrapper = frame.findViewById<View>(R.id.keyboard_view_wrapper)
        val strip = frame.findViewById<View>(R.id.strip_container)

        bar?.isVisible = !verticalMode
        dock?.isVisible = verticalMode
        kbWrapper?.isVisible = !verticalMode
        strip?.isVisible = !verticalMode && !compactMode

        val handleH = frame.resources.getDimensionPixelSize(R.dimen.config_floating_handle_height)
        val stripH = if (strip?.isVisible == true) frame.resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_height) else 0
        val extraH = if (verticalMode) 0 else (handleH + stripH)

        val minW = (180 * density).toInt()
        val maxW = (availW * 0.95f).toInt().coerceAtLeast(minW)
        val targetW = if (verticalMode) getVerticalWidth(frame.resources) else sv.mFloatingWidth.coerceIn(minW, maxW)

        val minBodyH = (if (compactMode) 48 * density else 140 * density).toInt()
        val maxBodyH = (availH - extraH).coerceAtLeast(minBodyH)
        val targetBodyH = if (compactMode) minBodyH else sv.mFloatingHeight.coerceIn(minBodyH, maxBodyH)
        val totalH = (targetBodyH + extraH).coerceAtMost(availH)

        val maxX = (availW - targetW).coerceAtLeast(0)
        val maxY = (availH - totalH).coerceAtLeast(0)

        val (x, y) = if (!hasCenteredThisSession) {
            hasCenteredThisSession = true
            val cx = maxX / 2
            val cy = maxY / 2
            savePosition(context, cx, cy)
            cx to cy
        } else {
            val (sx, sy) = readPosition(context, maxX / 2, maxY / 2)
            sx.coerceIn(0, maxX) to sy.coerceIn(0, maxY)
        }

        lp.gravity = Gravity.TOP or Gravity.START
        lp.width = targetW
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
        lp.setMargins(x, y, 0, 0)
        frame.layoutParams = lp

        val radius = 14f * density
        frame.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, radius)
            }
        }
        frame.clipToOutline = true
        sv.mColors.setColor(frame, ColorType.MAIN_BACKGROUND)
        setFloatingActiveFocus(frame, true)

        setupControls(frame, lp, availW, availH, extraH, minW, maxW, minBodyH, maxBodyH)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupControls(
        frame: View,
        lp: FrameLayout.LayoutParams,
        availW: Int,
        availH: Int,
        extraH: Int,
        minW: Int,
        maxW: Int,
        minBodyH: Int,
        maxBodyH: Int
    ) {
        val context = frame.context
        val dragBtn = frame.findViewById<ImageView>(R.id.drag_handle)
        val resizeBtn = frame.findViewById<ImageView>(R.id.resize_handle)
        val toggleBtn = frame.findViewById<ImageView>(R.id.toggle_keys_handle)
        val vertBtn = frame.findViewById<ImageView>(R.id.vertical_keys_handle)
        val enterBtn = frame.findViewById<ImageView>(R.id.enter_floating_handle)
        val delBtn = frame.findViewById<ImageView>(R.id.delete_floating_handle)
        val pinBtn = frame.findViewById<ImageView>(R.id.pin_floating_handle)
        val exitBtn = frame.findViewById<ImageView>(R.id.exit_floating_handle)

        val sv = Settings.getValues()
        listOfNotNull(dragBtn, resizeBtn, toggleBtn, vertBtn, enterBtn, delBtn, pinBtn, exitBtn).forEach {
            sv.mColors.setColor(it, ColorType.KEY_ICON)
        }

        dragBtn?.setOnTouchListener(object : View.OnTouchListener {
            private var downX = 0f
            private var downY = 0f
            private var startLeft = 0
            private var startTop = 0

            override fun onTouch(v: View, ev: MotionEvent): Boolean {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        isInteractingFloating = true
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                        downX = ev.rawX
                        downY = ev.rawY
                        startLeft = lp.leftMargin
                        startTop = lp.topMargin
                        AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, v, HapticEvent.KEY_PRESS)
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val curMaxX = (availW - frame.width.coerceAtLeast(lp.width)).coerceAtLeast(0)
                        val curMaxY = (availH - frame.height.coerceAtLeast(minBodyH + extraH)).coerceAtLeast(0)
                        lp.gravity = Gravity.TOP or Gravity.START
                        lp.leftMargin = (startLeft + (ev.rawX - downX)).toInt().coerceIn(0, curMaxX)
                        lp.topMargin = (startTop + (ev.rawY - downY)).toInt().coerceIn(0, curMaxY)
                        frame.layoutParams = lp
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        isInteractingFloating = false
                        savePosition(context, lp.leftMargin, lp.topMargin)
                        setFloating(frame)
                        return true
                    }
                }
                return false
            }
        })

        resizeBtn?.setOnTouchListener(object : View.OnTouchListener {
            private var downX = 0f
            private var downY = 0f
            private var startW = 0
            private var startH = 0
            private var startLeft = 0
            private var startBottom = 0
            private var lastW = 0
            private var lastH = 0

            override fun onTouch(v: View, ev: MotionEvent): Boolean {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        isInteractingFloating = true
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                        downX = ev.rawX
                        downY = ev.rawY
                        startW = lp.width.takeIf { it > 0 } ?: Settings.getValues().mFloatingWidth
                        startH = Settings.getValues().mFloatingHeight
                        startLeft = lp.leftMargin
                        startBottom = lp.topMargin + frame.height.coerceAtLeast(startH + extraH)
                        lastW = startW
                        lastH = startH
                        AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, v, HapticEvent.KEY_PRESS)
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val newW = (startW - (ev.rawX - downX)).toInt().coerceIn(minW, maxW)
                        val newH = (startH - (ev.rawY - downY)).toInt().coerceIn(minBodyH, maxBodyH)
                        val newLeft = (startLeft + (startW - newW)).coerceIn(0, (availW - newW).coerceAtLeast(0))
                        val newTotalH = newH + extraH
                        val newTop = (startBottom - newTotalH).coerceIn(0, (availH - newTotalH).coerceAtLeast(0))
                        if (kotlin.math.abs(newW - lastW) >= 4 || kotlin.math.abs(newH - lastH) >= 4) {
                            lastW = newW
                            lastH = newH
                            lp.gravity = Gravity.TOP or Gravity.START
                            lp.width = newW
                            lp.leftMargin = newLeft
                            lp.topMargin = newTop
                            frame.layoutParams = lp
                            setFloatingSize(context, newW, newH)
                            KeyboardSwitcher.getInstance().reloadKeyboard()
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        isInteractingFloating = false
                        savePosition(context, lp.leftMargin, lp.topMargin)
                        setFloating(frame)
                        return true
                    }
                }
                return false
            }
        })

        toggleBtn?.setOnClickListener {
            compactMode = !compactMode
            KeyboardLayoutSet.onSystemLocaleChanged()
            KeyboardSwitcher.getInstance().reloadKeyboard()
            setFloating(frame)
        }

        vertBtn?.setImageDrawable(KeyboardIconsSet.instance.getNewDrawable(KeyboardIconsSet.NAME_SHIFT_KEY, context))
        vertBtn?.setOnClickListener {
            verticalMode = !verticalMode
            setFloating(frame)
        }

        enterBtn?.setOnClickListener {
            KeyboardSwitcher.getInstance().mainKeyboardView?.onCodeInput(KeyCode.ENTER, 0, 0, false)
        }

        delBtn?.setOnClickListener {
            KeyboardSwitcher.getInstance().mainKeyboardView?.onCodeInput(KeyCode.DELETE, 0, 0, false)
        }

        pinBtn?.alpha = if (isFloatingPinned) 1.0f else 0.55f
        pinBtn?.setOnClickListener {
            isFloatingPinned = !isFloatingPinned
            pinBtn.alpha = if (isFloatingPinned) 1.0f else 0.55f
            setFloatingActiveFocus(frame, true)
        }

        exitBtn?.setOnClickListener {
            setFloatingKeyboardEnabled(context, false)
            disableFloating(frame)
            KeyboardLayoutSet.onSystemLocaleChanged()
            KeyboardSwitcher.getInstance().reloadKeyboard()
        }
    }

    private const val PREF_FLOATING_X = "floating_keyboard_x"
    private const val PREF_FLOATING_Y = "floating_keyboard_y"
}
