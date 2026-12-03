package com.fastcleaner.storagemanager.view

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.core.graphics.drawable.toDrawable
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.base.command.dp2px
import com.fastcleaner.storagemanager.base.command.safeClick


class DeleteVirusFileDialog(context: Context) : Dialog(context) {

    private var rootView: View? = null
    private var onClickListener: OnClickListener? = null

    private var path:String=""

    init {
        initializeDialog()
        setupClickListeners()
    }

    private fun initializeDialog() {
        val inflater = LayoutInflater.from(context)
        rootView = inflater.inflate(R.layout.dialog_delete_virus_file, null)
        setContentView(rootView!!)
        setupDialogProperties()
        setupWindowProperties()
    }

    private fun setupDialogProperties() {
        setCancelable(false)
        setCanceledOnTouchOutside(false)
    }

    private fun setupWindowProperties() {
        window?.apply {
            setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
            setGravity(Gravity.CENTER)
            val params = attributes.apply {
                width = dp2px(context, 320)
                height = WindowManager.LayoutParams.WRAP_CONTENT
            }
            attributes = params
        }
    }


    private fun setupClickListeners() {
        rootView?.apply {
            findViewById<Button>(R.id.bt_allow).safeClick {
                handleAllowClick()
            }

            findViewById<TextView>(R.id.tv_cancel).safeClick {
                handleCancelClick()
            }
        }
    }

    private fun handleAllowClick() {
        dismiss()
        onClickListener?.onAllow(path)
    }

    private fun handleCancelClick() {
        dismiss()
    }

    fun showDialog(path:String) {
        this.path=path
        if (rootView != null && !isShowing) {
            show()
        }
    }

    fun release() {
        if (isShowing) {
            dismiss()
        }
        onClickListener = null
        rootView = null
    }

    fun setOnClickListener(listener: OnClickListener) {
        this.onClickListener = listener
    }

    interface OnClickListener {
        fun onAllow(path:String)
    }
}