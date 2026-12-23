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
    private var isVerticalFloating = false
    private var isResizeMode = false
    private var swapFirstId = 0
    @JvmField var isInteractingFloating = false; private var hasCenteredThisSession = false

    @JvmStatic
    var isFloatingPinned = false
        private set

    @JvmStatic
    fun setFloatingActiveFocus(view: View?, active: Boolean) {
        val frame = view?.rootView?.findViewById<View>(R.id.main_keyboard_frame) ?: return
        frame.alpha = if (isFloatingPinned && Settings.getValues().mIsFloatingKeyboard && !active) 0.85f else 1.0f
    }

    @JvmStatic
    fun setFloating(view: View?) {
        if (isInteractingFloating) return
        val lp = view?.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        view.getWindowVisibleDisplayFrame(windowFrame)
        val navBarBottom = ViewCompat.getRootWindowInsets(view)
            ?.getInsets(WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.systemGestures())?.bottom ?: 0
        val bottomSafetyMargin = navBarBottom.coerceAtLeast(8.dpToPx(view.resources))
        windowFrame.bottom = (windowFrame.bottom - bottomSafetyMargin).coerceAtLeast(windowFrame.top + 1)
        extraHeight = getSuggestionStripHeight(view) + getFloatingHandleHeight(view.resources)
        val maxX0 = (windowFrame.right - windowFrame.left - (if (isVerticalFloating) getVerticalWidth(view.resources) else Settings.getValues().mFloatingWidth)).coerceAtLeast(0); val maxY0 = (windowFrame.bottom - windowFrame.top - extraHeight.toInt() - actualFloatingHeight).coerceAtLeast(0); val (x, y) = if (!hasCenteredThisSession) { hasCenteredThisSession = true; val cx = maxX0 / 2; val cy = maxY0 / 2; savePosition(view.context, cx, cy); cx to cy } else { readPosition(view.context, maxX0 / 2, maxY0 / 2) }
        if (DebugFlags.DEBUG_ENABLED)
            Log.d(TAG, "place floating view at $x, $y, width ${Settings.getValues().mFloatingWidth}, height $actualFloatingHeight")
        ViewLayoutUtils.placeViewAt(view, x, y, if (isVerticalFloating) getVerticalWidth(view.resources) else Settings.getValues().mFloatingWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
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

        view.findViewById<View>(R.id.keyboard_view_wrapper)?.isGone = Settings.getInstance().readShowToolbarOnly()
        KeyboardSwitcher.getInstance().mainKeyboardView?.requestLayout()
        view.findViewById<ImageView>(R.id.toggle_keys_handle)?.apply {
            setImageResource(if (isCompactFloating) R.drawable.ic_dpad_down else R.drawable.ic_dpad_up)
            Settings.getValues().mColors.setColor(this, ColorType.TOOL_BAR_KEY)
            setOnClickListener {
                AudioAndHapticFeedbackManager.getInstance()
                    .performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this, HapticEvent.KEY_PRESS)
                val anchorX = lp.leftMargin
                val anchorY = lp.topMargin
                isCompactFloating = !isCompactFloating; isVerticalFloating = false
                savePosition(context, anchorX, anchorY)
                setFloating(view)
                KeyboardSwitcher.getInstance().updateSoftInputWindowLayoutParameters()
                view.post { val curLp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return@post; curLp.leftMargin = anchorX; curLp.topMargin = anchorY; view.layoutParams = curLp }
            }
        }

        setupVerticalToggle(view, lp)
        view.findViewById<ImageView>(R.id.enter_floating_handle)?.apply {
            Settings.getValues().mColors.setColor(this, ColorType.TOOL_BAR_KEY)
            setOnClickListener {
                AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(helium314.keyboard.latin.common.Constants.CODE_ENTER, this, HapticEvent.KEY_PRESS)
                view.findViewById<helium314.keyboard.latin.KeyboardWrapperView>(R.id.keyboard_view_wrapper)?.keyboardActionListener?.onCodeInput(helium314.keyboard.latin.common.Constants.CODE_ENTER, 0, 0, false)
            }
        }
        view.findViewById<ImageView>(R.id.delete_floating_handle)?.apply {
            KeyboardIconsSet.instance.getNewDrawable("delete_key", context)?.let { setImageDrawable(it) }
            Settings.getValues().mColors.setColor(this, ColorType.TOOL_BAR_KEY)
            var rep: Runnable? = null
            setOnTouchListener { v, ev -> val l = view.findViewById<helium314.keyboard.latin.KeyboardWrapperView>(R.id.keyboard_view_wrapper)?.keyboardActionListener; when (ev.action) { MotionEvent.ACTION_DOWN -> { AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.DELETE, v, HapticEvent.KEY_PRESS); l?.onCodeInput(KeyCode.DELETE, 0, 0, false); val r = object : Runnable { override fun run() { l?.onCodeInput(KeyCode.DELETE, 0, 0, false); v.postDelayed(this, 50L) } }; rep = r; v.postDelayed(r, 400L); true }; MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { rep?.let { v.removeCallbacks(it) }; rep = null; true }; else -> false } }
        }
        view.findViewById<ImageView>(R.id.delete_floating_handle)?.let { setupDeleteHandle(it, view) }
        view.findViewById<ImageView>(R.id.pin_floating_handle)?.apply {
            isActivated = isFloatingPinned
            Settings.getValues().mColors.setColor(this, ColorType.CLIPBOARD_PIN)
            alpha = if (isFloatingPinned) 1.0f else 0.55f
            setOnClickListener {
                AudioAndHapticFeedbackManager.getInstance()
                    .performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this, HapticEvent.KEY_PRESS)
                isFloatingPinned = !isFloatingPinned
                isActivated = isFloatingPinned
                Settings.getValues().mColors.setColor(this, ColorType.CLIPBOARD_PIN)
                alpha = if (isFloatingPinned) 1.0f else 0.55f
                setFloatingActiveFocus(view, true)
            }
        }

        syncVerticalDock(view)
        view.post { KeyboardSwitcher.getInstance().updateSoftInputWindowLayoutParameters() }
        view.findViewById<ImageView>(R.id.drag_handle)?.setDragListener(view)
        view.findViewById<ImageView>(R.id.drag_handle)?.setOnLongClickListener { FloatingDiagnostics.exportReport(view.context, view.rootView?.findViewById(R.id.main_keyboard_frame), "compact=$isCompactFloating vert=$isVerticalFloating resize=$isResizeMode pin=$isFloatingPinned"); true }
        setupEdgeResizeMode(view, lp); view.findViewById<ImageView>(R.id.resize_handle)?.setResizeListener(lp); setupBottomHandleSwap(view)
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
        view.translationX = 0f
        view.translationY = 0f
        isCompactFloating = false
        isFloatingPinned = false
        setFloatingActiveFocus(view, true)
        view.findViewById<View>(R.id.keyboard_view_wrapper)?.isGone = Settings.getInstance().readShowToolbarOnly()
        view.findViewById<View>(R.id.float_handle_container)?.isGone = true
        view.findViewById<View>(R.id.vertical_float_dock)?.isGone = true
        view.findViewById<View>(R.id.suggestions_strip_toolbar_key)?.apply {
            setOnLongClickListener(null)
            setOnTouchListener(null)
        }
        applyFloatingRoundedCorners(view, false)
    }

    private fun setResizeBorderHighlight(view: View, active: Boolean) {
        val frame = view.findViewById<View>(R.id.main_keyboard_frame) ?: return
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            if (active) {
                val gd = android.graphics.drawable.GradientDrawable()
                gd.cornerRadius = 16.dpToPx(view.resources).toFloat()
                gd.setStroke(4.dpToPx(view.resources), android.graphics.Color.parseColor("#22C55E"))
                frame.foreground = gd
            } else {
                frame.foreground = null
            }
        }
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

    private fun setupDeleteHandle(v: ImageView, root: View) {
        KeyboardIconsSet.instance.getNewDrawable("delete_key", v.context)?.let { v.setImageDrawable(it) }
        Settings.getValues().mColors.setColor(v, ColorType.TOOL_BAR_KEY)
        var r: Runnable? = null
        v.setOnTouchListener { _, ev -> val l = root.findViewById<helium314.keyboard.latin.KeyboardWrapperView>(R.id.keyboard_view_wrapper)?.keyboardActionListener; when (ev.action) { MotionEvent.ACTION_DOWN -> { AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.DELETE, v, HapticEvent.KEY_PRESS); l?.onCodeInput(KeyCode.DELETE, 0, 0, false); val t = object : Runnable { override fun run() { l?.onCodeInput(KeyCode.DELETE, 0, 0, false); v.postDelayed(this, 50L) } }; r = t; v.postDelayed(t, 400L); true }; MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { r?.let { v.removeCallbacks(it) }; r = null; true }; else -> false } }
    }

    @JvmStatic
    fun getFloatingHandleHeight(resources: Resources) = resources.getDimension(R.dimen.config_floating_handle_height)

    @JvmStatic
    fun readPosition(context: Context, maxX: Int, maxY: Int): Pair<Int, Int> {
        val width = context.resources.displayMetrics.widthPixels
        val defaultX = ((width - Settings.getValues().mFloatingWidth) / 2).coerceAtLeast(0)
        val defaultY = (context.resources.displayMetrics.heightPixels / 2).coerceAtLeast(0)
        val x = context.prefs().getInt(Settings.PREF_FLOATING_POS_X_PREFIX + width, defaultX)
        val y = context.prefs().getInt(Settings.PREF_FLOATING_POS_Y_PREFIX + width, defaultY)
        if (maxX <= 0 || maxY <= 0) {
            return x.coerceAtLeast(0) to y.coerceAtLeast(0)
        }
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
        var downX = 0f; var downY = 0f; var baseX = 0f; var baseY = 0f; var curX = 0f; var curY = 0f
        val lp = view.layoutParams as ViewGroup.MarginLayoutParams
        setOnTouchListener { _, ev ->
            val sv = Settings.getValues()
            view.getWindowVisibleDisplayFrame(windowFrame); val curW = if (isVerticalFloating && view.width > 0) view.width else sv.mFloatingWidth; val maxX = (windowFrame.width() - curW).coerceAtLeast(0).toFloat()
            val curH = if (isVerticalFloating && view.height > 0) view.height.toFloat() else extraHeight + actualFloatingHeight; val maxY = (windowFrame.height() - curH).coerceAtLeast(0f)
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { isInteractingFloating = true; parent?.requestDisallowInterceptTouchEvent(true); downX = ev.rawX; downY = ev.rawY; baseX = lp.leftMargin.toFloat(); baseY = lp.topMargin.toFloat(); curX = baseX; curY = baseY; true }
                MotionEvent.ACTION_MOVE -> { curX = (baseX + ev.rawX - downX).coerceIn(0f, maxX); curY = (baseY + ev.rawY - downY).coerceIn(0f, maxY); view.translationX = 0f; view.translationY = 0f; lp.leftMargin = curX.toInt(); lp.topMargin = curY.toInt(); view.layoutParams = lp; KeyboardSwitcher.getInstance().updateSoftInputWindowLayoutParameters(); true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { isInteractingFloating = false; lp.leftMargin = curX.toInt(); lp.topMargin = curY.toInt(); view.translationX = 0f; view.translationY = 0f; view.layoutParams = lp; savePosition(context, lp.leftMargin, lp.topMargin); true }
                else -> false
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun View.setResizeListener(lp: ViewGroup.MarginLayoutParams) {
        var downX = 0f; var downY = 0f; var baseW = 0; var baseH = 0; var baseLeft = 0; var lastW = 0; var lastH = 0
        val target = parent?.parent as? View ?: rootView
        setOnTouchListener { _, ev ->
            val availW = windowFrame.width(); val availH = windowFrame.height()
            val minW = (minOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels) * 0.2).toInt().coerceAtLeast(200)
            val minH = (minW * 0.75).toInt()
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { isInteractingFloating = true; parent?.requestDisallowInterceptTouchEvent(true); downX = ev.rawX; downY = ev.rawY; baseW = Settings.getValues().mFloatingWidth; baseH = actualFloatingHeight; baseLeft = lp.leftMargin; lastW = baseW; lastH = baseH; setResizeBorderHighlight(target, true); true }
                MotionEvent.ACTION_MOVE -> { val maxW = (availW * 0.95f).toInt().coerceAtLeast(minW); val w = (baseW - (ev.rawX - downX)).toInt().coerceIn(minW, maxW); val newLeft = (baseLeft + (baseW - w)).coerceIn(0, (availW - w).coerceAtLeast(0)); val rawH = (baseH - (ev.rawY - downY)).toInt().coerceIn(minH, (availH - extraHeight.toInt()).coerceAtLeast(minH)); val maxTop = (availH - extraHeight.toInt() - rawH).coerceAtLeast(0); val newTop = (lp.topMargin + (lastH - rawH)).coerceIn(0, maxTop); if (kotlin.math.abs(w - lastW) >= 6 || kotlin.math.abs(rawH - lastH) >= 6) { lastW = w; lastH = rawH; lp.leftMargin = newLeft; lp.topMargin = newTop; lp.width = w; target.layoutParams = lp; setFloatingSize(context, w, rawH); KeyboardSwitcher.getInstance().reloadKeyboard(); KeyboardSwitcher.getInstance().updateSoftInputWindowLayoutParameters() }; true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { isInteractingFloating = false; savePosition(context, lp.leftMargin, lp.topMargin); setResizeBorderHighlight(target, false); setFloating(target); true }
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

    @JvmStatic
    fun isNumberRowOnlyMode(): Boolean = isCompactFloating && !isDpadShown && Settings.getValues().mIsFloatingKeyboard

    // mFloatingHeight does not consider whether everything or only the toolbar is shown
    private val actualFloatingHeight: Int
        get() {
            if (Settings.getInstance().readShowToolbarOnly()) return 0
            if (isNumberRowOnlyMode()) {
                return KeyboardSwitcher.getInstance().keyboard?.mMostCommonKeyHeight ?: 0
            }
            return Settings.getValues().mFloatingHeight
        }

    private fun makeVerticalIcon(r: Resources): android.graphics.drawable.Drawable { val d = android.graphics.drawable.GradientDrawable(); d.setColor(-1); d.cornerRadius = 2.dpToPx(r).toFloat(); d.setSize(4.dpToPx(r), 18.dpToPx(r)); return d }

    private fun setupVerticalToggle(v: View, lp: ViewGroup.MarginLayoutParams) { v.findViewById<ImageView>(R.id.vertical_keys_handle)?.apply { setImageDrawable(makeVerticalIcon(resources)); Settings.getValues().mColors.setColor(this, ColorType.TOOL_BAR_KEY); setOnClickListener { val ax = lp.leftMargin; val ay = lp.topMargin; isVerticalFloating = !isVerticalFloating; isCompactFloating = false; savePosition(context, ax, ay); setFloating(v); KeyboardSwitcher.getInstance().updateSoftInputWindowLayoutParameters(); v.post { val c = v.layoutParams as? ViewGroup.MarginLayoutParams ?: return@post; c.leftMargin = ax; c.topMargin = ay; v.layoutParams = c } } } }

    private fun syncVerticalDock(v: View) { val dock = v.findViewById<View>(R.id.vertical_float_dock) ?: return; v.findViewById<View>(R.id.strip_container)?.isGone = isVerticalFloating; v.findViewById<View>(R.id.keyboard_view_wrapper)?.isGone = isVerticalFloating || Settings.getInstance().readShowToolbarOnly(); v.findViewById<View>(R.id.float_handle_container)?.isGone = isVerticalFloating; dock.isVisible = isVerticalFloating; if (isVerticalFloating) buildVerticalColumns(v); val lp = v.layoutParams; if (lp != null) { lp.width = if (isVerticalFloating) ViewGroup.LayoutParams.WRAP_CONTENT else Settings.getValues().mFloatingWidth; v.layoutParams = lp } }

    private fun fillColActions(v: View, col: ViewGroup) { col.removeAllViews(); val sz = 36.dpToPx(v.resources); val ids = listOf(R.id.suggestions_strip_toolbar_key, R.id.pinned_keys, R.id.toolbar); val btns = ArrayList<android.widget.ImageButton>(); ids.forEach { id -> val g = v.findViewById<View>(id); if (g is android.widget.ImageButton && g.isVisible) btns.add(g) else if (g is ViewGroup && g.isVisible) for (k in 0 until g.childCount) { val c = g.getChildAt(k); if (c is android.widget.ImageButton && c.isVisible) btns.add(c) } }; btns.forEach { src -> val b = android.widget.ImageButton(v.context); b.setImageDrawable(src.drawable?.constantState?.newDrawable()?.mutate()); b.background = null; b.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER; val pd = 6.dpToPx(v.resources); b.setPadding(pd, pd, pd, pd); b.setOnClickListener { src.performClick() }; b.setOnLongClickListener { src.performLongClick() }; col.addView(b, ViewGroup.LayoutParams(sz, sz)) } }

    private fun fillColNumbers(v: View, col: ViewGroup) { col.removeAllViews(); val sz = 36.dpToPx(v.resources); val c = Settings.getValues().mColors.get(ColorType.KEY_TEXT); val kw = v.findViewById<helium314.keyboard.latin.KeyboardWrapperView>(R.id.keyboard_view_wrapper); listOf("1","2","3","4","5","6","7","8","9","0").forEach { d -> val tv = android.widget.TextView(v.context); tv.text = d; tv.setTextColor(c); tv.textSize = 15f; tv.gravity = android.view.Gravity.CENTER; tv.setOnClickListener { kw?.keyboardActionListener?.onCodeInput(d[0].code, 0, 0, false) }; col.addView(tv, ViewGroup.LayoutParams(sz, sz)) }; val del = ImageView(v.context); del.scaleType = ImageView.ScaleType.FIT_CENTER; val pd = 6.dpToPx(v.resources); del.setPadding(pd, pd, pd, pd); setupDeleteHandle(del, v); col.addView(del, ViewGroup.LayoutParams(sz, sz)) }

    private fun fillColControls(v: View, col: ViewGroup) { col.removeAllViews(); val sz = 36.dpToPx(v.resources); val pd = 6.dpToPx(v.resources); val ids = listOf(R.id.toggle_keys_handle, R.id.vertical_keys_handle, R.id.drag_handle, R.id.enter_floating_handle, R.id.delete_floating_handle, R.id.pin_floating_handle, R.id.exit_floating_handle); ids.forEach { id -> val s = v.findViewById<ImageView>(id) ?: return@forEach; if (!s.isVisible && id != R.id.vertical_keys_handle) return@forEach; val iv = ImageView(v.context); iv.setImageDrawable(s.drawable?.constantState?.newDrawable()?.mutate()); iv.scaleType = ImageView.ScaleType.FIT_CENTER; iv.setPadding(pd, pd, pd, pd); if (id == R.id.drag_handle) iv.setDragListener(v) else if (id == R.id.delete_floating_handle) setupDeleteHandle(iv, v) else iv.setOnClickListener { s.performClick() }; col.addView(iv, ViewGroup.LayoutParams(sz, sz)) } }

    private fun buildVerticalColumns(v: View) { v.findViewById<ViewGroup>(R.id.vfloat_col_actions)?.let { fillColActions(v, it) }; v.findViewById<ViewGroup>(R.id.vfloat_col_numbers)?.let { fillColNumbers(v, it) }; v.findViewById<ViewGroup>(R.id.vfloat_col_controls)?.let { fillColControls(v, it) } }

    private fun setupEdgeResizeMode(v: View, lp: ViewGroup.MarginLayoutParams) {
        val f = v.rootView?.findViewById<View>(R.id.main_keyboard_frame) ?: return
        setResizeBorderHighlight(f, isResizeMode)
        v.findViewById<ImageView>(R.id.resize_handle)?.setOnClickListener {
            isResizeMode = !isResizeMode
            setResizeBorderHighlight(f, isResizeMode)
        }
        attachEdgeTouch(v, f, lp)
    }

    private fun attachEdgeTouch(v: View, f: View, lp: ViewGroup.MarginLayoutParams) {
        var mask = 0
        var dx0 = 0f
        var dy0 = 0f
        var bw = 0
        var bh = 0
        var bx = 0
        var by = 0
        val tol = 26.dpToPx(v.resources).toFloat()
        f.setOnTouchListener { _, ev -> FloatingDiagnostics.logTouch(ev, f, "frame");
            if (!isResizeMode) return@setOnTouchListener false
            val loc = IntArray(2)
            f.getLocationOnScreen(loc)
            val lx = ev.rawX - loc[0]
            val ly = ev.rawY - loc[1]
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    mask = (if (lx <= tol) 1 else if (lx >= f.width - tol) 2 else 0) or
                           (if (ly <= tol) 4 else if (ly >= f.height - tol) 8 else 0)
                    if (mask == 0) return@setOnTouchListener false; isInteractingFloating = true
                    f.parent?.requestDisallowInterceptTouchEvent(true)
                    dx0 = ev.rawX
                    dy0 = ev.rawY
                    bw = Settings.getValues().mFloatingWidth
                    bh = actualFloatingHeight
                    bx = lp.leftMargin
                    by = lp.topMargin
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (mask == 0) return@setOnTouchListener false
                    applyEdgeDelta(v, lp, mask, (ev.rawX - dx0).toInt(), (ev.rawY - dy0).toInt(), bw, bh, bx, by)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val h = mask != 0; isInteractingFloating = false
                    mask = 0
                    h
                }
                else -> false
            }
        }
    }

    private fun applyEdgeDelta(v: View, lp: ViewGroup.MarginLayoutParams, m: Int, dx: Int, dy: Int, bw: Int, bh: Int, bx: Int, by: Int) {
        val avW = windowFrame.width()
        val avH = windowFrame.height()
        val minW = (minOf(v.resources.displayMetrics.widthPixels, v.resources.displayMetrics.heightPixels) * 0.2).toInt().coerceAtLeast(200)
        val minH = (minW * 0.75).toInt()
        var nw = bw
        var nh = bh
        var nx = bx
        var ny = by
        if ((m and 2) != 0) nw = (bw + dx).coerceIn(minW, avW - bx)
        if ((m and 1) != 0) {
            nw = (bw - dx).coerceIn(minW, bx + bw)
            nx = bx + (bw - nw)
        }
        if ((m and 8) != 0) nh = (bh + dy).coerceIn(minH, (avH - extraHeight.toInt() - by).coerceAtLeast(minH))
        if ((m and 4) != 0) {
            nh = (bh - dy).coerceIn(minH, by + bh)
            ny = by + (bh - nh)
        }
        lp.leftMargin = nx
        lp.topMargin = ny
        v.layoutParams = lp
        savePosition(v.context, nx, ny)
        setFloatingSize(v.context, nw, nh)
        KeyboardSwitcher.getInstance().reloadKeyboard()
        KeyboardSwitcher.getInstance().updateSoftInputWindowLayoutParameters()
    }

    private fun setupBottomHandleSwap(v: View) {
        val bar = v.findViewById<ViewGroup>(R.id.float_handle_container) ?: return
        val prefs = v.context.prefs()
        val saved = prefs.getString("float_bar_order", "") ?: ""
        if (saved.isNotEmpty()) {
            val map = HashMap<String, View>()
            for (k in 0 until bar.childCount) {
                val c = bar.getChildAt(k)
                map[v.resources.getResourceEntryName(c.id)] = c
            }
            val ordered = saved.split(",").mapNotNull { map.remove(it) }
            if (ordered.size == bar.childCount) {
                bar.removeAllViews()
                ordered.forEach { bar.addView(it) }
            }
        }
        attachSwapClicks(v, bar)
    }

    private fun attachSwapClicks(v: View, bar: ViewGroup) {
        for (k in 0 until bar.childCount) {
            val item = bar.getChildAt(k)
            item.setOnLongClickListener {
                swapFirstId = if (swapFirstId == item.id) 0 else item.id
                for (j in 0 until bar.childCount) {
                    bar.getChildAt(j).alpha = if (bar.getChildAt(j).id == swapFirstId) 0.45f else 1f
                }
                true
            }
            if (item.id != R.id.drag_handle && item.id != R.id.delete_floating_handle && item.id != R.id.resize_handle) {
                val old = item
                old.setOnTouchListener { _, ev ->
                    if (swapFirstId != 0 && ev.action == MotionEvent.ACTION_UP) {
                        swapTwoHandles(v, bar, swapFirstId, old.id)
                        true
                    } else false
                }
            }
        }
    }

    private fun swapTwoHandles(v: View, bar: ViewGroup, id1: Int, id2: Int) {
        swapFirstId = 0
        for (j in 0 until bar.childCount) bar.getChildAt(j).alpha = 1f
        if (id1 == id2) return
        val list = (0 until bar.childCount).map { bar.getChildAt(it) }.toMutableList()
        val i1 = list.indexOfFirst { it.id == id1 }
        val i2 = list.indexOfFirst { it.id == id2 }
        if (i1 < 0 || i2 < 0) return
        val tmp = list[i1]
        list[i1] = list[i2]
        list[i2] = tmp
        bar.removeAllViews()
        list.forEach { bar.addView(it) }
        v.context.prefs().edit {
            putString("float_bar_order", list.joinToString(",") { v.resources.getResourceEntryName(it.id) })
        }
    }

    fun isVerticalMode(): Boolean = isVerticalFloating

    fun getVerticalWidth(r: Resources): Int = 112.dpToPx(r)
}
