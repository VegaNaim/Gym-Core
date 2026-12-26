package com.gymcore.app.ui

import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.viewpager2.adapter.FragmentStateAdapter

class MainPagerAdapter(fragmentActivity: FragmentActivity) : FragmentStateAdapter(fragmentActivity) {
    override fun createFragment(position: Int): Fragment = when (position) {
        1 -> NutritionFragment()
        2 -> AnalyticsFragment()
        3 -> ProFragment()
        else -> WorkoutFragment()
    }

    override fun getItemCount(): Int = 4
}
