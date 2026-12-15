package com.example.basekotlin.ui.duplicate.adapter
import android.content.Context
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.example.basekotlin.R
import com.example.basekotlin.base.tap
import com.example.basekotlin.data.files.StorageFile
import com.example.basekotlin.databinding.ItemFileEntryBinding

class DuplicateFilesAdapter(
    context: Context,
    private val selected: MutableSet<String>,
    private val onSelectionChanged: () -> Unit
) : RecyclerView.Adapter<DuplicateFilesAdapter.Holder>() {

    private var files: List<StorageFile> = emptyList()
    private var groupStarts: Map<Int, Set<String>> = emptyMap()
    private var itemToGroupStart: Map<Int, Int> = emptyMap()

    private val density = context.resources.displayMetrics.density
    private val thumbPx = (56 * density).toInt().coerceAtLeast(1)
    private val iconPadPx = (10 * density).toInt()
    private val groupTopGapPx = (12 * density).toInt()

    fun submitData(
        newFiles: List<StorageFile>,
        newGroupStarts: Map<Int, Set<String>>,
        newItemToGroupStart: Map<Int, Int>
    ) {
        files = newFiles
        groupStarts = newGroupStarts
        itemToGroupStart = newItemToGroupStart
        notifyDataSetChanged()
    }

    inner class Holder(val b: ItemFileEntryBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder = Holder(
        ItemFileEntryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun getItemCount() = files.size

    override fun onBindViewHolder(holder: Holder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isEmpty()) {
            onBindViewHolder(holder, position)
            return
        }
        bindSelection(holder, position, files[position])
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val file = files[position]
        val extension = file.name.substringAfterLast('.', "").lowercase()
        val isFullIcon = extension in AUDIO_EXTENSIONS || extension in APP_EXTENSIONS
        val (icon, iconBg) = when (extension) {
            in PHOTO_EXTENSIONS -> R.drawable.ic_file_photo to R.drawable.bg_file_photo
            in VIDEO_EXTENSIONS -> R.drawable.ic_file_video to R.drawable.bg_file_video
            in AUDIO_EXTENSIONS -> R.drawable.iv_audio to 0
            in APP_EXTENSIONS -> R.drawable.iv_apk to 0
            else -> R.drawable.ic_file_other to R.drawable.bg_file_other
        }
        if (isFullIcon) {
            holder.b.ivIcon.background = null
            holder.b.ivIcon.setPadding(0, 0, 0, 0)
        } else {
            holder.b.ivIcon.setBackgroundResource(iconBg)
            holder.b.ivIcon.setPadding(iconPadPx, iconPadPx, iconPadPx, iconPadPx)
        }
        holder.b.ivIcon.setImageResource(icon)
        val showThumb = extension in PHOTO_EXTENSIONS || extension in VIDEO_EXTENSIONS
        holder.b.ivThumb.visibility = if (showThumb) View.VISIBLE else View.GONE
        holder.b.ivThumb.clipToOutline = true
        if (showThumb) {
            Glide.with(holder.b.ivThumb).load(file.file).override(thumbPx, thumbPx)
                .diskCacheStrategy(DiskCacheStrategy.RESOURCE).centerCrop()
                .into(holder.b.ivThumb)
        } else {
            Glide.with(holder.b.ivThumb).clear(holder.b.ivThumb)
        }
        holder.b.tvName.text = file.name
        holder.b.tvSize.text = Formatter.formatFileSize(holder.itemView.context, file.sizeBytes)
        bindSelection(holder, position, file)
        holder.b.groupHeader.tap {
            val startPos = holder.bindingAdapterPosition
            if (startPos == RecyclerView.NO_POSITION) return@tap
            val paths = groupStarts[startPos] ?: return@tap
            if (selected.containsAll(paths)) selected.removeAll(paths) else selected.addAll(paths)
            notifyItemRangeChanged(startPos, paths.size, PAYLOAD_CHECK)
            onSelectionChanged()
        }
        holder.b.fileCard.tap {
            val row = holder.bindingAdapterPosition
            if (row == RecyclerView.NO_POSITION) return@tap
            val clicked = files[row]
            if (!selected.add(clicked.path)) selected.remove(clicked.path)
            notifyItemChanged(row, PAYLOAD_CHECK)
            val headerPos = itemToGroupStart[row]
            if (headerPos != null && headerPos != row) {
                notifyItemChanged(headerPos, PAYLOAD_CHECK)
            }
            onSelectionChanged()
        }
    }

    private fun bindSelection(holder: Holder, position: Int, file: StorageFile) {
        holder.b.ivCheck.setImageResource(
            if (file.path in selected) R.drawable.ic_opt_checkbox_checked
            else R.drawable.ic_opt_checkbox_blank
        )
        val groupPaths = groupStarts[position]
        holder.b.groupHeader.visibility = if (groupPaths == null) View.GONE else View.VISIBLE
        (holder.b.groupHeader.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            val targetTop = if (groupPaths != null && position > 0) groupTopGapPx else 0
            if (lp.topMargin != targetTop) {
                lp.topMargin = targetTop
                holder.b.groupHeader.layoutParams = lp
            }
        }
        holder.b.ivGroupCheck.setImageResource(
            if (groupPaths != null && selected.containsAll(groupPaths)) R.drawable.ic_opt_checkbox_checked
            else R.drawable.ic_opt_checkbox_blank
        )
    }

    companion object {
        private const val PAYLOAD_CHECK = "check"
        val PHOTO_EXTENSIONS = setOf(
            "jpg", "png", "jpeg", "bmp", "heic", "cr2", "eps", "tif", "tiff",
            "svg", "nef", "gif", "psd", "raw", "webp"
        )
        val VIDEO_EXTENSIONS = setOf(
            "mp4", "mkv", "avi", "mov", "qt", "rmvb", "swf", "flv", "3gp", "ts",
            "mpg", "mpeg", "m4v", "m2v", "f4v", "ogv", "3g2", "webm", "divx", "mts", "vob"
        )
        val AUDIO_EXTENSIONS = setOf("mp3", "wav", "flac", "m4a", "opus")
        val APP_EXTENSIONS = setOf("apk", "apks", "xapk")
    }
}
