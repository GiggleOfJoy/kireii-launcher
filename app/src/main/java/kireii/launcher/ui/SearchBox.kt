package kireii.launcher.ui

import android.app.Activity
import android.content.Context
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText

/** A box of the theme for one line of text. */
object SearchBox {
    fun create(activity: Activity, hint: String, changed: (String) -> Unit): EditText =
        EditText(activity).apply {
            background = SymbianUi.panelDrawable(true)
            setTextColor(SymbianUi.PANEL_TEXT)
            setHintTextColor(SymbianUi.PANEL_TEXT_DIM)
            this.hint = hint
            textSize = 17f
            inputType = InputType.TYPE_CLASS_TEXT
            // Without these a keyboard may cover the whole screen when it is wide.
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI or
                EditorInfo.IME_FLAG_NO_FULLSCREEN
            setSingleLine(true)
            isFocusableInTouchMode = true
            val side = SymbianUi.dp(activity, 12)
            val above = SymbianUi.dp(activity, 9)
            setPadding(side, above, side, above)
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable) = changed(s.toString())
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            })
        }

    /** Puts the cursor into the box and opens the keyboard. */
    fun open(box: EditText) {
        box.requestFocus()
        box.post {
            Compat.service<InputMethodManager>(box.context, Context.INPUT_METHOD_SERVICE)
                ?.showSoftInput(box, 0)
        }
    }

    fun close(box: EditText) {
        Compat.service<InputMethodManager>(box.context, Context.INPUT_METHOD_SERVICE)
            ?.hideSoftInputFromWindow(box.windowToken, 0)
    }
}
