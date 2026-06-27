package com.example.mistyapp2.ui.adapter

import com.example.mistyapp2.R

import com.example.mistyapp2.model.MistyDevice

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView

class MistyAdapter(
    private val onRobotClicked: (MistyDevice) -> Unit
) : ListAdapter<MistyDevice, MistyAdapter.MistyViewHolder>(DIFF_CALLBACK) {

    class MistyViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val nameText: TextView = view.findViewById(R.id.robotNameText)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MistyViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_misty, parent, false)
        return MistyViewHolder(view)
    }

    override fun onBindViewHolder(holder: MistyViewHolder, position: Int) {
        val robot = getItem(position)
        holder.nameText.text = "MISTY_${robot.name}"
        holder.itemView.setOnClickListener { onRobotClicked(robot) }
    }

    companion object {
        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<MistyDevice>() {
            override fun areItemsTheSame(old: MistyDevice, new: MistyDevice) = old.address == new.address
            override fun areContentsTheSame(old: MistyDevice, new: MistyDevice) = old == new
        }
    }
}
