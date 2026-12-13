/*
 * Copyright (C) 2011 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */
package helium314.keyboard.latin.suggestions

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.Context
import android.content.SharedPreferences
import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.DragEvent
import android.view.GestureDetector
import android.view.GestureDetector.SimpleOnGestureListener
import android.view.LayoutInflater
import android.view.MotionEvent

import android.view.View
import android.view.View.OnLongClickListener
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RelativeLayout

import android.widget.TextView
import androidx.core.view.doOnNextLayout
import androidx.core.view.isVisible
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Colors
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.define.DebugFlags
import helium314.keyboard.latin.settings.DebugSettings
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.ToolbarMode
import helium314.keyboard.latin.utils.addPinnedKey
import helium314.keyboard.latin.utils.createToolbarKey
import helium314.keyboard.latin.utils.dpToPx
import helium314.keyboard.latin.utils.getEnabledToolbarKeys
import helium314.keyboard.latin.utils.getPinnedToolbarKeys
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.removeFirst
import helium314.keyboard.latin.utils.removePinnedKey
import helium314.keyboard.latin.utils.setToolbarButtonsActivatedStateOnPrefChange
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.min
import androidx.core.view.isGone
import helium314.keyboard.latin.utils.onClickToolbarKey
import helium314.keyboard.latin.utils.onLongClickToolbarKey
import helium314.keyboard.latin.utils.swapToolbarKeys
import kotlinx.coroutines.Dispatchers

import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@SuppressLint("InflateParams")
class SuggestionStripView(context: Context, attrs: AttributeSet?, defStyle: Int) :
    RelativeLayout(context, attrs, defStyle), View.OnClickListener, OnLongClickListener, OnSharedPreferenceChangeListener {

    /** Construct a [SuggestionStripView] for showing suggestions to be picked by the user. */
    constructor(context: Context, attrs: AttributeSet?) : this(context, attrs, R.attr.suggestionStripViewStyle)

    interface Listener {
        fun pickSuggestionManually(word: SuggestedWordInfo?)
        fun onCodeInput(primaryCode: Int, x: Int, y: Int, isKeyRepeat: Boolean)
        fun removeSuggestion(word: String?)
        fun removeExternalSuggestions()
        fun onSwipeDownOnToolbar()
    }

    private val moreSuggestionsContainer: View
    private val wordViews = ArrayList<TextView>()
    private val debugInfoViews = ArrayList<TextView>()
    private val dividerViews = ArrayList<View>()

    init {
        val inflater = LayoutInflater.from(context)
        inflater.inflate(R.layout.suggestions_strip, this)
        moreSuggestionsContainer = inflater.inflate(R.layout.more_suggestions, null)

        val colors = Settings.getValues().mColors
        colors.setBackground(this, ColorType.STRIP_BACKGROUND)
        repeat(SuggestedWords.MAX_SUGGESTIONS) {
            val word = TextView(context, null, R.attr.suggestionWordStyle)
            word.contentDescription = resources.getString(R.string.spoken_empty_suggestion)
            word.setOnClickListener(this)
            word.setOnLongClickListener(this)
            colors.setBackground(word, ColorType.STRIP_BACKGROUND)
            wordViews.add(word)
            val divider = inflater.inflate(R.layout.suggestion_divider, null)
            dividerViews.add(divider)
            val info = TextView(context, null, R.attr.suggestionWordStyle)
            info.setTextColor(colors.get(ColorType.KEY_TEXT))
            info.setTextSize(TypedValue.COMPLEX_UNIT_DIP, DEBUG_INFO_TEXT_SIZE_IN_DIP)
            debugInfoViews.add(info)
        }

        DEBUG_SUGGESTIONS = context.prefs().getBoolean(DebugSettings.PREF_SHOW_SUGGESTION_INFOS, Defaults.PREF_SHOW_SUGGESTION_INFOS)
    }

        // toolbar views, drawables and setup
    private val toolbar: ViewGroup = findViewById(R.id.toolbar)
    private val toolbarContainer: View = findViewById(R.id.toolbar_container)
    private val pinnedKeys: ViewGroup = findViewById(R.id.pinned_keys)
    private val suggestionsStrip: ViewGroup = findViewById(R.id.suggestions_strip)
    private val dedicatedSuggestionsStrip: ViewGroup = findViewById(R.id.dedicated_suggestions_strip)
    private val toolbarExpandKey = findViewById<ImageButton>(R.id.suggestions_strip_toolbar_key)
    private var isVoiceListening = false

    private val incognitoIcon = KeyboardIconsSet.instance.getNewDrawable(ToolbarKey.INCOGNITO.name, context)
    private val toolbarArrowIcon = KeyboardIconsSet.instance.getNewDrawable(KeyboardIconsSet.NAME_TOOLBAR_KEY, context)
    private val defaultToolbarBackground: Drawable = toolbarExpandKey.background
    private val enabledToolKeyBackground = GradientDrawable()
    private var direction = 1 // 1 if LTR, -1 if RTL

    private val toolbarKeyLayoutParams = LinearLayout.LayoutParams(
        resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_edge_key_width),
        LinearLayout.LayoutParams.MATCH_PARENT
    )

    private var suggestedWords = SuggestedWords.emptyInstance

    init {
        val colors = Settings.getValues().mColors

        // expand key
        // weird way of setting size (default is config_suggestions_strip_edge_key_width)
        // but better not change it or people will complain
        val toolbarHeight = min(toolbarExpandKey.layoutParams.height, resources.getDimension(R.dimen.config_suggestions_strip_height).toInt())
        toolbarExpandKey.layoutParams.height = toolbarHeight
        toolbarExpandKey.layoutParams.width = toolbarHeight // we want it square
        colors.setBackground(toolbarExpandKey, ColorType.STRIP_BACKGROUND) // necessary because background is re-used for defaultToolbarBackground
        colors.setColor(toolbarExpandKey, ColorType.TOOL_BAR_EXPAND_KEY)
        colors.setColor(toolbarExpandKey.background, ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND)

        // background indicator for pinned keys
        val color = colors.get(ColorType.TOOL_BAR_KEY_ENABLED_BACKGROUND) or -0x1000000 // ignore alpha (in Java this is more readable 0xFF000000)
        enabledToolKeyBackground.colors = intArrayOf(color, Color.TRANSPARENT)
        enabledToolKeyBackground.gradientType = GradientDrawable.RADIAL_GRADIENT
        enabledToolKeyBackground.gradientRadius = resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_height) / 2.1f

        val mToolbarMode = if (isGone) ToolbarMode.HIDDEN else Settings.getValues().mToolbarMode
        if (mToolbarMode == ToolbarMode.TOOLBAR_KEYS) {
            setToolbarVisibility(true)
        }

                // toolbar keys setup (no need to hide them any more when locked, because then suggestion strip is gone anyway
        for (key in getEnabledToolbarKeys(context.prefs())) {
            val button = createToolbarKey(context, key)
            button.layoutParams = createToolbarKeyLayoutParams()
            setupKey(button, colors)
            toolbar.addView(button)
        }
        for (pinnedKey in getPinnedToolbarKeys(context.prefs())) {
            val button = createToolbarKey(context, pinnedKey)
            button.layoutParams = createToolbarKeyLayoutParams()
            setupKey(button, colors)
            pinnedKeys.addView(button)
            val pinnedKeyInToolbar = toolbar.findViewWithTag<View>(pinnedKey)
            if (pinnedKeyInToolbar != null && Settings.getValues().mQuickPinToolbarKeys)
                pinnedKeyInToolbar.background = enabledToolKeyBackground
        }
                toolbarContainer.doOnNextLayout {
            // set min with of the toolbar so the weight of the toolbar keys actually does something
            // todo: results in requestLayout() improperly called by android.widget.LinearLayout during layout: running second layout pass
            toolbar.minimumWidth = toolbarContainer.width
            fitFloatingToolbarKeysIfNeeded()
        }

        applyDedicatedStripHeight()
        updateKeys()
    }

    private fun isHidePinnedOnSuggEnabled(): Boolean = context.prefs().getBoolean(Defaults.KEY_HIDE_PINNED_ON_SUGG, Defaults.PREF_HIDE_PINNED_ON_SUGG)

    fun onSuggestionPickedRestoreToolbar() { if (isHidePinnedOnSuggEnabled()) { clear(); updateKeys() } }

    private fun isDedicatedRowEnabled(): Boolean =
        context.prefs().getBoolean(Defaults.KEY_DEDICATED_SUGGESTIONS_ROW, Defaults.PREF_DEDICATED_SUGGESTIONS_ROW)

    private fun applyDedicatedStripHeight() {
        val heightDp = context.prefs().getInt(
            Defaults.KEY_DEDICATED_SUGGESTIONS_ROW_HEIGHT,
            Defaults.PREF_DEDICATED_SUGGESTIONS_ROW_HEIGHT
        ).coerceIn(1, 60)
        val lp = dedicatedSuggestionsStrip.layoutParams ?: return
        val heightPx = heightDp.dpToPx(resources)
        if (lp.height != heightPx) {
            lp.height = heightPx
            dedicatedSuggestionsStrip.layoutParams = lp
        }
    }

    private fun updateDedicatedStripVisibility(hasSuggestions: Boolean) {
        if (!isDedicatedRowEnabled()) {
            dedicatedSuggestionsStrip.isGone = true
            return
        }
        applyDedicatedStripHeight()
        val shouldShow = hasSuggestions && !isVoiceListening && !isExternalSuggestionVisible
        dedicatedSuggestionsStrip.isVisible = shouldShow
        if (shouldShow && toolbarContainer.isVisible) {
            suggestionsStrip.isGone = true
            pinnedKeys.isGone = true
        }
    }


    private fun createToolbarKeyLayoutParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_edge_key_width),
            LinearLayout.LayoutParams.MATCH_PARENT
        )
    }

    private fun fitFloatingToolbarKeysIfNeeded() {
        val fitEnabled = context.prefs().getBoolean(
            Defaults.KEY_FLOATING_FIT_TOOLBAR_KEYS,
            Defaults.PREF_FLOATING_FIT_TOOLBAR_KEYS
        )
        if (!fitEnabled) return

        val isFloating = Settings.getValues().mIsFloatingKeyboard
        if (!isFloating) return
        val defaultKeyWidth = resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_edge_key_width)
        val totalWidth = if (width > 0) width else resources.displayMetrics.widthPixels
        val expandWidth = if (toolbarExpandKey.isVisible) toolbarExpandKey.layoutParams.width else 0
        val availableWidth = (totalWidth - expandWidth).coerceAtLeast(1)

        // Ajustar botones anclados (pinnedKeys)
        val visiblePinned = (0 until pinnedKeys.childCount)
            .map { pinnedKeys.getChildAt(it) }
            .filter { it.isVisible }
        if (visiblePinned.isNotEmpty()) {
            val targetPinnedWidth = if (isFloating) {
                (availableWidth / visiblePinned.size).coerceAtMost(defaultKeyWidth)
            } else {
                defaultKeyWidth
            }
            for (child in visiblePinned) {
                val lp = child.layoutParams as? LinearLayout.LayoutParams ?: continue
                if (lp.width != targetPinnedWidth || lp.weight != 1f) {
                    lp.width = targetPinnedWidth
                    lp.weight = 1f
                    child.layoutParams = lp
                }
                if (child is ImageButton) {
                    child.scaleType = ImageView.ScaleType.FIT_CENTER
                    val pad = if (isFloating && targetPinnedWidth < defaultKeyWidth) {
                        (targetPinnedWidth * 0.18f).toInt().coerceAtLeast(2)
                    } else {
                        resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_edge_key_width) / 4
                    }
                    child.setPadding(pad, pad, pad, pad)
                }
            }
        }

        // Ajustar botones de la barra expandida (toolbar)
        val visibleToolbar = (0 until toolbar.childCount)
            .map { toolbar.getChildAt(it) }
            .filter { it.isVisible }
        if (visibleToolbar.isNotEmpty()) {
            val targetToolbarWidth = if (isFloating) {
                (availableWidth / visibleToolbar.size).coerceAtMost(defaultKeyWidth)
            } else {
                defaultKeyWidth
            }
            for (child in visibleToolbar) {
                val lp = child.layoutParams as? LinearLayout.LayoutParams ?: continue
                if (lp.width != targetToolbarWidth || lp.weight != 1f) {
                    lp.width = targetToolbarWidth
                    lp.weight = 1f
                    child.layoutParams = lp
                }
                if (child is ImageButton) {
                    child.scaleType = ImageView.ScaleType.FIT_CENTER
                    val pad = if (isFloating && targetToolbarWidth < defaultKeyWidth) {
                        (targetToolbarWidth * 0.18f).toInt().coerceAtLeast(2)
                    } else {
                        resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_edge_key_width) / 4
                    }
                    child.setPadding(pad, pad, pad, pad)
                }
            }
        }
    }


    private lateinit var listener: Listener
    private var startIndexOfMoreSuggestions = 0
    private var isExternalSuggestionVisible = false // Required to disable the more suggestions if other suggestions are visible
    private val layoutHelper = SuggestionStripLayoutHelper(context, attrs, defStyle, wordViews, dividerViews, debugInfoViews)
    private val moreSuggestionsView = moreSuggestionsContainer.findViewById<MoreSuggestionsView>(R.id.more_suggestions_view).apply {
        val slidingListener = object : SimpleOnGestureListener() {
            override fun onScroll(down: MotionEvent?, me: MotionEvent, deltaX: Float, deltaY: Float): Boolean {
                if (down == null) return false
                val dy = me.y - down.y
                val dx = me.x - down.x

                if (Settings.getValues().mToolbarSwipeDownToHide && dy > 50.dpToPx(resources) && abs(dy) > abs(dx)) {
                    listener.onSwipeDownOnToolbar()
                    return true
                }

                return if (!isExternalSuggestionVisible && toolbarContainer.visibility != VISIBLE && deltaY > 0 && dy < (-10).dpToPx(resources)) showMoreSuggestions()
                else false
            }
        }
        gestureDetector = GestureDetector(context, slidingListener)
    }

    // public stuff

    val isShowingMoreSuggestionPanel get() = moreSuggestionsView.isShowingInParent

    /** A connection back to the input method. */
    fun setListener(newListener: Listener, inputView: View) {
        listener = newListener
        moreSuggestionsView.listener = newListener
        moreSuggestionsView.mainKeyboardView = inputView.findViewById(R.id.keyboard_view)
    }

    fun setRtl(isRtlLanguage: Boolean) {
        val newLayoutDirection: Int
        if (!Settings.getValues().mVarToolbarDirection)
            newLayoutDirection = LAYOUT_DIRECTION_LOCALE
        else {
            newLayoutDirection = if (isRtlLanguage) LAYOUT_DIRECTION_RTL else LAYOUT_DIRECTION_LTR
            direction = if (isRtlLanguage) -1 else 1
            toolbarExpandKey.scaleX = (if (toolbarContainer.visibility != VISIBLE) 1f else -1f) * direction
        }
                layoutDirection = newLayoutDirection
        suggestionsStrip.layoutDirection = newLayoutDirection
        dedicatedSuggestionsStrip.layoutDirection = newLayoutDirection
    }

    fun setToolbarVisibility(toolbarVisible: Boolean) {
        if (isDedicatedRowEnabled()) {
            pinnedKeys.isVisible = !toolbarVisible
            suggestionsStrip.isGone = true
            toolbarContainer.isVisible = toolbarVisible
        } else {
            pinnedKeys.isVisible = !toolbarVisible
            suggestionsStrip.isVisible = !toolbarVisible
            toolbarContainer.isVisible = toolbarVisible
        }

        if (DEBUG_SUGGESTIONS) {
            val activeStrip = if (isDedicatedRowEnabled()) dedicatedSuggestionsStrip else suggestionsStrip
            for (view in debugInfoViews) {
                view.visibility = activeStrip.visibility
            }
        }

        toolbarExpandKey.scaleX = (if (toolbarVisible) -1f else 1f) * direction
    }

    fun setSuggestions(suggestions: SuggestedWords, isRtlLanguage: Boolean) {
        clear()
        setRtl(isRtlLanguage)
        suggestedWords = suggestions
        val targetStrip = if (isDedicatedRowEnabled()) dedicatedSuggestionsStrip else suggestionsStrip
        startIndexOfMoreSuggestions = layoutHelper.layoutAndReturnStartIndexOfMoreSuggestions(
            context, suggestedWords, targetStrip, this
        )
        isExternalSuggestionVisible = false
        val hasWords = !suggestions.isEmpty() && suggestions.wordCountToShow > 0
        updateDedicatedStripVisibility(hasWords)
        updateKeys()
        applyHidePinnedState(hasWords)
    }

    fun setExternalSuggestionView(view: View?, addCloseButton: Boolean) {
        clear()
        isExternalSuggestionVisible = true
        updateDedicatedStripVisibility(false)


        if (addCloseButton) {
            val wrapper = LinearLayout(context)
            suggestionsStrip.doOnNextLayout {
                wrapper.layoutParams = LinearLayout.LayoutParams(suggestionsStrip.width - 30.dpToPx(resources), LayoutParams.MATCH_PARENT)
            }
            wrapper.addView(view)
            suggestionsStrip.addView(wrapper)

            val closeButton = createToolbarKey(context, ToolbarKey.CLOSE_HISTORY)
            closeButton.layoutParams = toolbarKeyLayoutParams
            setupKey(closeButton, Settings.getValues().mColors)
            closeButton.setOnClickListener {
                listener.removeExternalSuggestions()
            }
            suggestionsStrip.addView(closeButton)
        } else {
            suggestionsStrip.addView(view)
        }

        if (Settings.getValues().mAutoHideToolbar) setToolbarVisibility(false)
    }

    fun setMoreSuggestionsHeight(remainingHeight: Int) {
        layoutHelper.setMoreSuggestionsHeight(remainingHeight)
    }

    fun dismissMoreSuggestionsPanel() {
        moreSuggestionsView.dismissPopupKeysPanel()
    }

    // overrides: necessarily public, but not used from outside

        override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) {
        setToolbarButtonsActivatedStateOnPrefChange(pinnedKeys, key)
        setToolbarButtonsActivatedStateOnPrefChange(toolbar, key)
        if (key == Defaults.KEY_DEDICATED_SUGGESTIONS_ROW ||
            key == Defaults.KEY_DEDICATED_SUGGESTIONS_ROW_HEIGHT ||
            key == Defaults.KEY_DEDICATED_SUGGESTIONS_ROW_COUNT
        ) {
            applyDedicatedStripHeight()
            updateDedicatedStripVisibility(!suggestedWords.isEmpty() && suggestedWords.wordCountToShow > 0)
            updateKeys()
        }
        if (key == Settings.PREF_ALWAYS_INCOGNITO_MODE)
            GlobalScope.launch { delay(10); withContext(Dispatchers.Main) { updateKeys() } }
    }


    override fun onVisibilityChanged(view: View, visibility: Int) {
        super.onVisibilityChanged(view, visibility)
        // workaround for a bug with inline suggestions views that just keep showing up otherwise, https://github.com/HeliBorg/HeliBoard/pull/386
        if (view === this)
            suggestionsStrip.visibility = visibility
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        dismissMoreSuggestionsPanel()
    }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        // Called by the framework when the size is known. Show the important notice if applicable.
        // This may be overridden by showing suggestions later, if applicable.
        if (w != oldw) {
            post { fitFloatingToolbarKeysIfNeeded() }
        }
    }


    override fun dispatchPopulateAccessibilityEvent(event: AccessibilityEvent): Boolean {
        // Don't populate accessibility event with suggested words and voice key.
        return true
    }

    override fun onInterceptTouchEvent(motionEvent: MotionEvent): Boolean {
        // Detecting sliding up finger to show MoreSuggestionsView.
        return moreSuggestionsView.shouldInterceptTouchEvent(motionEvent)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(motionEvent: MotionEvent): Boolean {
        moreSuggestionsView.touchEvent(motionEvent)
        return true
    }

    override fun onClick(view: View) {
        val tag = view.tag
        if (tag is ToolbarKey) {
            onClickToolbarKey(view) { listener.onCodeInput(it, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, false) }
            return
        }
        AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this, HapticEvent.KEY_PRESS)
        if (view === toolbarExpandKey) {
            setToolbarVisibility(toolbarContainer.visibility != VISIBLE)
        }

        // tag for word views is set in SuggestionStripLayoutHelper (setupWordViewsTextAndColor, layoutPunctuationSuggestions)
        if (tag is Int) {
            if (tag >= suggestedWords.size) {
                return
            }
            val wordInfo = suggestedWords.getInfo(tag)
            listener.pickSuggestionManually(wordInfo)
            if (pinnedKeys.childCount > 0) { clear(); updateKeys() }
        }
    }

    override fun onLongClick(view: View): Boolean {
        if (view.tag is ToolbarKey) {
            onLongClickToolbarKey(view)
            return true
        }
        AudioAndHapticFeedbackManager.getInstance().performHapticFeedback(this, HapticEvent.KEY_LONG_PRESS)
        return if (view is TextView && wordViews.contains(view)) {
            onLongClickSuggestion(view)
        } else {
            showMoreSuggestions()
        }
    }

        // actually private stuff

    private fun onLongClickToolbarKey(view: View) {
        val tag = view.tag as? ToolbarKey ?: return
        val isMoveEnabled = context.prefs().getBoolean(Defaults.KEY_MOVE_PINNED_KEYS, Defaults.PREF_MOVE_PINNED_KEYS)

        if (isMoveEnabled) {
            val parentGroup = view.parent as? ViewGroup ?: return
            if (parentGroup === toolbar || parentGroup === pinnedKeys) {
                AudioAndHapticFeedbackManager.getInstance().performHapticFeedback(this, HapticEvent.KEY_LONG_PRESS)
                val clipData = ClipData.newPlainText("toolbar_key", tag.name)
                val shadowBuilder = View.DragShadowBuilder(view)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    view.startDragAndDrop(clipData, shadowBuilder, view, 0)
                } else {
                    @Suppress("DEPRECATION")
                    view.startDrag(clipData, shadowBuilder, view, 0)
                }
                return
            }
        }

        if (!Settings.getValues().mQuickPinToolbarKeys || view.parent === pinnedKeys) {
            onLongClickToolbarKey(view) { code, isRepeat -> listener.onCodeInput(code, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, isRepeat) }
        } else if (view.parent === toolbar) {
            AudioAndHapticFeedbackManager.getInstance().performHapticFeedback(this, HapticEvent.KEY_LONG_PRESS)
            val pinnedKeyView = pinnedKeys.findViewWithTag<View>(tag)
            if (pinnedKeyView == null) {
                addKeyToPinnedKeys(tag)
                toolbar.findViewWithTag<View>(tag).background = enabledToolKeyBackground
                addPinnedKey(context.prefs(), tag)
            } else {
                removePinnedKey(context.prefs(), tag)
                toolbar.findViewWithTag<View>(tag).background = defaultToolbarBackground.constantState?.newDrawable(resources)
                pinnedKeys.removeView(pinnedKeyView)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility") // no need for View#performClick, we only return false mostly anyway

    private fun onLongClickSuggestion(wordView: TextView): Boolean {
        var showIcon = true
        if (wordView.tag is Int) {
            val index = wordView.tag as Int
            val type = suggestedWords.getInfo(index).sourceDict
            if (type == Dictionary.DICTIONARY_USER_TYPED || type == Dictionary.DICTIONARY_HARDCODED)
                showIcon = false
        }
        if (showIcon) {
            val icon = KeyboardIconsSet.instance.getNewDrawable(KeyboardIconsSet.NAME_BIN, context)!!
            Settings.getValues().mColors.setColor(icon, ColorType.REMOVE_SUGGESTION_ICON)
            val w = icon.intrinsicWidth
            val h = icon.intrinsicHeight
            wordView.setCompoundDrawablesWithIntrinsicBounds(icon, null, null, null)
            wordView.ellipsize = TextUtils.TruncateAt.END
            val downOk = AtomicBoolean(false)
            wordView.setOnTouchListener { _, motionEvent ->
                if (motionEvent.action == MotionEvent.ACTION_UP && downOk.get()) {
                    val x = motionEvent.x
                    val y = motionEvent.y
                    if (0 < x && x < w && 0 < y && y < h) {
                        removeSuggestion(wordView)
                        wordView.cancelLongPress()
                        wordView.isPressed = false
                        return@setOnTouchListener true
                    }
                } else if (motionEvent.action == MotionEvent.ACTION_DOWN) {
                    val x = motionEvent.x
                    val y = motionEvent.y
                    if (0 < x && x < w && 0 < y && y < h) {
                        downOk.set(true)
                    }
                }
                false
            }
        }
        if (DebugFlags.DEBUG_ENABLED && (isShowingMoreSuggestionPanel || !showMoreSuggestions())) {
            showSourceDict(wordView)
            return true
        }
        return showMoreSuggestions()
    }

    private fun showMoreSuggestions(): Boolean {
        if (suggestedWords.size <= startIndexOfMoreSuggestions) {
            return false
        }
        if (!moreSuggestionsView.show(
                suggestedWords, startIndexOfMoreSuggestions, moreSuggestionsContainer, layoutHelper, this
        ))
            return false
        for (i in 0..<startIndexOfMoreSuggestions) {
            wordViews[i].isPressed = false
        }
        return true
    }

    private fun showSourceDict(wordView: TextView) {
        val word = wordView.text.toString()
        val index = wordView.tag as? Int ?: return
        val suggestedWords = suggestedWords
        if (index >= suggestedWords.size) return
        val info = suggestedWords.getInfo(index)
        if (info.word != word) return

        if (isShowingMoreSuggestionPanel) {
            moreSuggestionsView.dismissPopupKeysPanel()
        }
        var text = info.sourceDict.mDictType + ":" + info.sourceDict.mLocale
        if (index == 1 && suggestedWords.typedWordInfo != null && suggestedWords.typedWordInfo.sourceDict.mDictType != Dictionary.TYPE_USER_TYPED) {
            val dict = suggestedWords.typedWordInfo.sourceDict
            text += "\n${suggestedWords.typedWordInfo.word}: ${dict.mDictType}:${dict.mLocale}"
        }
        KeyboardSwitcher.getInstance().showToast(text, true)
    }

    private fun removeSuggestion(wordView: TextView) {
        val word = wordView.text.toString()
        listener.removeSuggestion(word)
        moreSuggestionsView.dismissPopupKeysPanel()
        // show suggestions, but without the removed word
        val newSuggestedWords = SuggestedWords(
            suggestedWords.filter { it.word != word },
            suggestedWords.rawSuggestions?.filter { it.word != word },
            suggestedWords.typedWordInfo, suggestedWords.typedWordValid, suggestedWords.willAutoCorrect,
            suggestedWords.isObsoleteSuggestions, suggestedWords.inputStyle, suggestedWords.sequenceNumber
        )
        setSuggestions(newSuggestedWords, direction != 1)
        suggestionsStrip.isVisible = true

        // Show the toolbar if no suggestions are left and the "Auto show toolbar" setting is enabled
        if (this.suggestedWords.isEmpty() && Settings.getValues().mAutoShowToolbar) {
            setToolbarVisibility(true)
        }
    }

        private fun clear() {
        suggestionsStrip.removeAllViews()
        dedicatedSuggestionsStrip.removeAllViews()
        if (DEBUG_SUGGESTIONS) removeAllDebugInfoViews()
        if (isDedicatedRowEnabled()) {
            suggestionsStrip.isGone = true
            dedicatedSuggestionsStrip.isGone = true
        } else if (!toolbarContainer.isVisible) {
            suggestionsStrip.isVisible = true
        }
        dismissMoreSuggestionsPanel()
        for (word in wordViews) {
            word.setOnTouchListener(null)
        }
    }

    private fun removeAllDebugInfoViews() {
        for (debugInfoView in debugInfoViews) {
            val parent = debugInfoView.parent
            if (parent is ViewGroup) {
                parent.removeView(debugInfoView)
            }
        }
    }

            fun updateVoiceKey() {
        val show = true
        toolbar.findViewWithTag<View>(ToolbarKey.VOICE)?.isVisible = show
        pinnedKeys.findViewWithTag<View>(ToolbarKey.VOICE)?.isVisible = show
    }

    fun setVoiceListeningState(isListening: Boolean) {
        isVoiceListening = isListening
        updateDedicatedStripVisibility(!suggestedWords.isEmpty() && suggestedWords.wordCountToShow > 0)
        val voiceViews = listOfNotNull(
            toolbar.findViewWithTag<View>(ToolbarKey.VOICE),
            pinnedKeys.findViewWithTag<View>(ToolbarKey.VOICE)
        )
        for (view in voiceViews) {
            if (!isListening) {
                Settings.getValues().mColors.setBackground(view, ColorType.STRIP_BACKGROUND)
            } else {
                val greenCircle = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    gradientType = GradientDrawable.RADIAL_GRADIENT
                    colors = intArrayOf(0xAA00C853.toInt(), Color.TRANSPARENT)
                    gradientRadius = resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_height) / 1.9f
                }
                view.background = greenCircle
            }
        }
    }



    private fun updateKeys() {
        updateVoiceKey()
        val settingsValues = Settings.getValues()

        val toolbarIsExpandable = settingsValues.mToolbarMode == ToolbarMode.EXPANDABLE
        if (settingsValues.mIncognitoModeEnabled) {
            toolbarExpandKey.setImageDrawable(incognitoIcon)
            toolbarExpandKey.isVisible = true
        } else {
            toolbarExpandKey.setImageDrawable(toolbarArrowIcon)
            toolbarExpandKey.isVisible = toolbarIsExpandable
        }

        toolbarExpandKey.setOnClickListener(if (!toolbarIsExpandable) null else this)
        if (isDedicatedRowEnabled()) {
            pinnedKeys.isVisible = !toolbarContainer.isVisible
            suggestionsStrip.isGone = true
        } else {
            pinnedKeys.visibility = suggestionsStrip.visibility
        }
        isExternalSuggestionVisible = false
        fitFloatingToolbarKeysIfNeeded()
        applyHidePinnedState(!suggestedWords.isEmpty() && suggestedWords.wordCountToShow > 0 && !isDedicatedRowEnabled())
    }


    private fun applyHidePinnedState(hasSugg: Boolean) {
        if (isDedicatedRowEnabled()) return
        if (pinnedKeys.childCount > 0) {
            pinnedKeys.isVisible = !hasSugg
            toolbarContainer.isGone = true
            suggestionsStrip.isVisible = hasSugg
            return
        }
        if (!isHidePinnedOnSuggEnabled()) return
        val tk = Settings.getValues().mToolbarMode == ToolbarMode.TOOLBAR_KEYS
        pinnedKeys.isGone = hasSugg || tk
        toolbarContainer.isGone = hasSugg || !tk
        suggestionsStrip.isVisible = hasSugg
    }

    private fun addKeyToPinnedKeys(pinnedKey: ToolbarKey) {
        val original = toolbar.findViewWithTag<ImageButton>(pinnedKey) ?: return
        // copy the original key to a new ImageButton
        val copy = ImageButton(context, null, R.attr.suggestionWordStyle)
        copy.tag = pinnedKey
        copy.scaleType = original.scaleType
        copy.scaleX = original.scaleX
        copy.scaleY = original.scaleY
        copy.contentDescription = original.contentDescription
        copy.setImageDrawable(original.drawable)
        copy.layoutParams = createToolbarKeyLayoutParams()
        copy.isActivated = original.isActivated
        setupKey(copy, Settings.getValues().mColors)
        pinnedKeys.addView(copy)
        fitFloatingToolbarKeysIfNeeded()
    }


        private fun setupKey(view: ImageButton, colors: Colors) {
        view.setOnClickListener(this)
        view.setOnLongClickListener(this)
        (view.layoutParams as LinearLayout.LayoutParams).weight = 1f
        colors.setColor(view, ColorType.TOOL_BAR_KEY)
        colors.setBackground(view, ColorType.STRIP_BACKGROUND)

        view.setOnDragListener { targetView, event ->
            val draggedView = event.localState as? View ?: return@setOnDragListener false
            val targetParent = targetView.parent as? ViewGroup ?: return@setOnDragListener false

            if (draggedView.parent !== targetParent) return@setOnDragListener false

            when (event.action) {
                DragEvent.ACTION_DRAG_STARTED -> true
                DragEvent.ACTION_DRAG_ENTERED -> {
                    if (draggedView !== targetView) {
                        targetView.alpha = 0.5f
                    }
                    true
                }
                DragEvent.ACTION_DRAG_EXITED -> {
                    targetView.alpha = 1.0f
                    true
                }
                DragEvent.ACTION_DROP -> {
                    targetView.alpha = 1.0f
                    if (draggedView !== targetView) {
                        val key1 = draggedView.tag as? ToolbarKey
                        val key2 = targetView.tag as? ToolbarKey
                        if (key1 != null && key2 != null) {
                            swapViewsInContainer(targetParent, draggedView, targetView)
                            val isPinned = targetParent === pinnedKeys
                            swapToolbarKeys(context.prefs(), isPinned, key1, key2)
                            AudioAndHapticFeedbackManager.getInstance()
                                .performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, targetView, HapticEvent.KEY_PRESS)
                        }
                    }
                    true
                }
                DragEvent.ACTION_DRAG_ENDED -> {
                    targetView.alpha = 1.0f
                    draggedView.alpha = 1.0f
                    true
                }
                else -> false
            }
        }
    }

    private fun swapViewsInContainer(container: ViewGroup, view1: View, view2: View) {
        val index1 = container.indexOfChild(view1)
        val index2 = container.indexOfChild(view2)
        if (index1 == -1 || index2 == -1 || index1 == index2) return

        if (index1 < index2) {
            container.removeViewAt(index2)
            container.removeViewAt(index1)
            container.addView(view2, index1)
            container.addView(view1, index2)
        } else {
            container.removeViewAt(index1)
            container.removeViewAt(index2)
            container.addView(view1, index2)
            container.addView(view2, index1)
        }
    }

    companion object {

        @JvmField
        var DEBUG_SUGGESTIONS = false
        private const val DEBUG_INFO_TEXT_SIZE_IN_DIP = 6.5f
        private val TAG = SuggestionStripView::class.java.simpleName
    }
}
