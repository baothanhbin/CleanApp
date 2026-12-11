package com.example.basekotlin.dialog.permission

import android.content.Context
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseDialog
import com.example.basekotlin.databinding.DialogFeatureAccessBinding
import com.example.basekotlin.base.tap

class FeatureAccessDialog(
    context: Context,
    @DrawableRes icon: Int,
    @StringRes title: Int,
    private val isGranted: () -> Boolean,
    private val request: () -> Unit,
) : BaseDialog<DialogFeatureAccessBinding>(context, true) {
    init {
        binding.ivIcon.setImageResource(icon)
        binding.tvName.setText(title)
        refresh()
    }

    override fun setBinding() = DialogFeatureAccessBinding.inflate(layoutInflater)

    override fun onStart() {
        super.onStart()
        window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    override fun bindView() {
        binding.btnCancel.tap { dismiss() }
        binding.permissionRow.tap { if (!isGranted()) request() }
    }

    fun refresh() {
        val granted = isGranted()
        binding.swState.setImageResource(if (granted) R.drawable.iv_sw_on else R.drawable.iv_sw_off)
        binding.permissionRow.isEnabled = !granted
        if (granted && isShowing) dismiss()
    }
}
