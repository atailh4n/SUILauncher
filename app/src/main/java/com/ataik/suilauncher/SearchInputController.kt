package com.ataik.suilauncher

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText

/**
 * The invisible [EditText] that receives IME input for both search and inline
 * folder rename. One field keeps focus, text selection and the IME session
 * continuous while the launcher swaps the visible mode.
 */
internal class SearchInputController(
    private val activity: Activity,
    private val onQueryChanged: (String) -> Unit,
    private val onRenameChanged: (String) -> Unit,
    private val onRenameCommitted: () -> Unit,
    private val onClosed: () -> Unit,
) {
    private enum class Target { SEARCH, RENAME }

    private var target = Target.SEARCH

    val view: EditText = buildField(activity)

    fun openSearch() = open(initial = "", target = Target.SEARCH)

    fun openRename(initialName: String) = open(initial = initialName, target = Target.RENAME)

    fun close() {
        hideKeyboard()
        view.clearFocus()
        view.visibility = View.GONE
        onClosed()
    }

    @Suppress("DEPRECATION")
    private fun open(initial: String, target: Target) {
        this.target = target
        view.imeOptions = when (target) {
            Target.RENAME -> EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            Target.SEARCH -> EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        }
        view.visibility = View.VISIBLE
        view.setText(initial)
        view.setSelection(initial.length)
        view.requestFocus()
        view.post {
            activity.getSystemService(InputMethodManager::class.java)
                .showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun hideKeyboard() {
        activity.getSystemService(InputMethodManager::class.java)
            .hideSoftInputFromWindow(view.windowToken, 0)
    }

    private fun buildField(context: Context): EditText = EditText(context).apply {
        background = null
        setPadding(0, 0, 0, 0)
        includeFontPadding = false
        setTextColor(Color.TRANSPARENT)
        setHighlightColor(Color.TRANSPARENT)
        setHintTextColor(Color.TRANSPARENT)
        isCursorVisible = false
        setTextIsSelectable(false)
        isLongClickable = false
        setSingleLine(true)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        visibility = View.GONE
        typeface = resources.getFont(R.font.jbmono_regular)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)

        setOnEditorActionListener { _, actionId, _ ->
            when {
                target == Target.RENAME &&
                    (actionId == EditorInfo.IME_ACTION_DONE ||
                        actionId == EditorInfo.IME_ACTION_SEARCH) -> {
                    onRenameCommitted()
                    true
                }
                actionId == EditorInfo.IME_ACTION_SEARCH -> {
                    hideKeyboard()
                    true
                }
                else -> false
            }
        }

        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val text = s?.toString().orEmpty()
                when (target) {
                    Target.SEARCH -> onQueryChanged(text)
                    Target.RENAME -> onRenameChanged(text)
                }
            }

            override fun afterTextChanged(s: Editable?) = Unit
        })
    }
}
