package com.fastcleaner.storagemanager.adapter


import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.fastcleaner.storagemanager.ui.fragment.HomeFragment
import com.fastcleaner.storagemanager.ui.fragment.ToolBoxFragment


class ViewPagerAdapter(fragmentActivity: FragmentActivity) : FragmentStateAdapter(fragmentActivity) {
    override fun getItemCount(): Int = 2
    override fun createFragment(position: Int): Fragment {
        return when (position) {
            0 -> HomeFragment()
            else-> ToolBoxFragment()
        }
    }
}