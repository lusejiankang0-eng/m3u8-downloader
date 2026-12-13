package com.example.m3u8sniffer
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
class M3U8Adapter(private val onDownload: (M3U8Item) -> Unit) : RecyclerView.Adapter<M3U8Adapter.VH>() {
    private val list = mutableListOf<M3U8Item>()
    fun submit(items: List<M3U8Item>) { list.clear(); list.addAll(items); notifyDataSetChanged() }
    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val urlText: TextView = view.findViewById(R.id.itemUrl)
        val downloadBtn: Button = view.findViewById(R.id.itemDownload)
    }
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH = VH(LayoutInflater.from(parent.context).inflate(R.layout.item_m3u8, parent, false))
    override fun onBindViewHolder(holder: VH, position: Int) { val item = list[position]; holder.urlText.text = item.url; holder.downloadBtn.setOnClickListener { onDownload(item) } }
    override fun getItemCount(): Int = list.size
}