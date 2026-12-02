package com.mticon.mentorapp.adapters

import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.mticon.mentorapp.fragments.DiscoverFragment
import com.mticon.mentorapp.fragments.FeedFragment
import com.mticon.mentorapp.fragments.FollowingFragment

class CommunityPagerAdapter(fragmentActivity: FragmentActivity) : FragmentStateAdapter(fragmentActivity) {

    override fun getItemCount(): Int = 3

    override fun createFragment(position: Int): Fragment {
        return when (position) {
            0 -> FeedFragment.newInstance()
            1 -> DiscoverFragment.newInstance()
            2 -> FollowingFragment.newInstance()
            else -> FeedFragment.newInstance()
        }
    }
}