package com.example.basekotlin.dialog.network

import android.content.Context
import android.view.ViewGroup
import com.example.basekotlin.base.BaseDialog
import com.example.basekotlin.databinding.DialogNoInternetBinding
import com.example.basekotlin.base.tap

class NoInternetDialog(context: Context, private val onSettings: () -> Unit) :
    BaseDialog<DialogNoInternetBinding>(context, true) {

    override fun setBinding() = DialogNoInternetBinding.inflate(layoutInflater)

    override fun onStart() {
        super.onStart()
        window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    override fun bindView() {
        binding.tvMessage.setSingleLine(false)
        binding.tvMessage.ellipsize = null
        binding.btnCancel.tap { dismiss() }
        binding.btnSettings.tap {
            dismiss()
            onSettings()
        }
    }
}
