package com.example.basekotlin.base

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.viewbinding.ViewBinding
import com.example.basekotlin.R
import com.example.basekotlin.util.SystemUtil

abstract class BaseFragment<VB : ViewBinding> : Fragment() {

    private var _binding: VB? = null
    private var insetContainer: View? = null
    protected val binding: VB
        get() = requireNotNull(_binding) { "Binding is only available between onCreateView and onDestroyView" }

    abstract fun setBinding(
        inflater: LayoutInflater?,
        container: ViewGroup?,
        saveInstanceState: Bundle?,
    ): VB

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = setBinding(inflater, container, savedInstanceState)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        SystemUtil.setLocale(context)
        applySystemBarInsets()

        getData()
        initView()
        bindView()
    }

    private fun applySystemBarInsets() {
        val topBar = binding.root.findViewById<View>(R.id.topBar) ?: return
        val initialTopMargin = (topBar.layoutParams as? ConstraintLayout.LayoutParams)?.topMargin ?: return
        val container = binding.root.findViewById<View>(R.id.contentContainer) ?: binding.root
        insetContainer = container
        ViewCompat.setOnApplyWindowInsetsListener(container) { _, insets ->
            topBar.updateLayoutParams<ConstraintLayout.LayoutParams> {
                topMargin = initialTopMargin + insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            }
            insets
        }
        ViewCompat.requestApplyInsets(container)
    }

    open fun getData() {

    }

    open fun initView() {

    }

    open fun bindView() {

    }

    override fun onDestroyView() {
        insetContainer?.let { ViewCompat.setOnApplyWindowInsetsListener(it, null) }
        insetContainer = null
        super.onDestroyView()
        _binding = null
    }


    fun startNextActivity(actClass: Class<*>, bundle: Bundle?) {
        var bundle = bundle
        val intent = Intent(requireActivity(), actClass)
        if (bundle == null) {
            bundle = Bundle()
        }
        intent.putExtras(bundle)
        startActivity(intent)
        requireActivity().overridePendingTransition(R.anim.in_right, R.anim.out_left)
    }

}
