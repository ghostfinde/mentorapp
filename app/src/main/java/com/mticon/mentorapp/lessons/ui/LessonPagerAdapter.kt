package com.mticon.mentorapp.lessons.ui

import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.viewpager2.adapter.FragmentStateAdapter

class LessonPagerAdapter(
    activity: FragmentActivity,
    private val lessonId: String,
    private val cardCount: Int
) : FragmentStateAdapter(activity) {
    override fun getItemCount() = cardCount
    override fun createFragment(position: Int): Fragment = LessonCardFragment.new(lessonId, position)
}
