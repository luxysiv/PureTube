package com.luxysiv.puretube.ui.player

import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.luxysiv.puretube.R
import com.luxysiv.puretube.data.model.CommentItem
import com.luxysiv.puretube.ui.views.ChannelAvatarView
import com.luxysiv.puretube.ui.views.dp

/** Hành động trong sheet bình luận; adapter chỉ phát id, view giữ logic tải. */
internal enum class CommentAction {
    NONE,
    LOAD_MORE,
    RETRY_COMMENTS,
    OPEN_YOUTUBE,
    LOAD_REPLIES,
    RETRY_REPLIES,
    LOAD_MORE_REPLIES
}

/**
 * Một dòng phẳng trong sheet bình luận.
 *
 * Dùng dữ liệu thuần (không lambda) để DiffUtil so sánh nội dung ổn định và
 * không dựng lại cả danh sách khi chỉ một phản hồi đổi trạng thái.
 */
internal data class CommentSheetItem(
    val key: String,
    val kind: Kind,
    val comment: CommentItem? = null,
    val indent: Boolean = false,
    val label: String = "",
    val action: CommentAction = CommentAction.NONE,
    val actionCommentId: String = "",
    val count: Int = 0
) {
    enum class Kind {
        HEADER,
        COMMENT,
        ACTION,
        STATUS
    }
}

internal class CommentSheetAdapter(
    private val onAction: (CommentAction, String) -> Unit,
    private val onClose: () -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private var items: List<CommentSheetItem> = emptyList()

    fun submit(newItems: List<CommentSheetItem>) {
        val old = items
        val result = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = old.size

            override fun getNewListSize(): Int = newItems.size

            override fun areItemsTheSame(oldPosition: Int, newPosition: Int): Boolean =
                old[oldPosition].key == newItems[newPosition].key

            override fun areContentsTheSame(oldPosition: Int, newPosition: Int): Boolean =
                old[oldPosition] == newItems[newPosition]
        })
        items = newItems
        result.dispatchUpdatesTo(this)
    }

    override fun getItemCount(): Int = items.size

    override fun getItemViewType(position: Int): Int = when (items[position].kind) {
        CommentSheetItem.Kind.HEADER -> TYPE_HEADER
        CommentSheetItem.Kind.COMMENT -> TYPE_COMMENT
        CommentSheetItem.Kind.ACTION -> TYPE_ACTION
        CommentSheetItem.Kind.STATUS -> TYPE_STATUS
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val context = parent.context
        return when (viewType) {
            TYPE_HEADER -> HeaderHolder(
                LayoutInflater.from(context)
                    .inflate(R.layout.view_player_comments_header, parent, false)
            )

            TYPE_COMMENT -> CommentHolder(
                LayoutInflater.from(context)
                    .inflate(R.layout.view_player_comment_row, parent, false)
            )

            else -> TextHolder(TextView(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setPadding(
                    context.dp(16f),
                    context.dp(8f),
                    context.dp(16f),
                    context.dp(8f)
                )
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            })
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = items[position]
        when (holder) {
            is HeaderHolder -> holder.bind(item.count)
            is CommentHolder -> holder.bind(item)
            is TextHolder -> holder.bind(item)
        }
    }

    private inner class HeaderHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val count: TextView = view.findViewById(R.id.comment_sheet_count)
        private val close: ImageView = view.findViewById(R.id.comment_sheet_close)

        fun bind(total: Int) {
            count.text = if (total > 0) total.toString() else ""
            close.setOnClickListener { onClose() }
        }
    }

    private inner class CommentHolder(view: View) : RecyclerView.ViewHolder(view) {
        fun bind(item: CommentSheetItem) {
            val comment = item.comment ?: return
            bindCommentRow(itemView, comment) {
                onAction(CommentAction.LOAD_REPLIES, comment.id)
            }
            itemView.setPadding(
                if (item.indent) itemView.context.dp(42f) else 0,
                itemView.paddingTop,
                itemView.paddingRight,
                itemView.paddingBottom
            )
        }
    }

    private inner class TextHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val text: TextView = view as TextView

        fun bind(item: CommentSheetItem) {
            text.text = item.label
            val isAction = item.kind == CommentSheetItem.Kind.ACTION &&
                item.action != CommentAction.NONE
            text.isClickable = isAction
            text.isFocusable = isAction
            text.setTextColor(
                ContextCompat.getColor(
                    text.context,
                    if (isAction) R.color.pure_tertiary else R.color.pure_on_surface_variant
                )
            )
            text.setTypeface(
                text.typeface,
                if (isAction) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
            )
            text.setOnClickListener {
                if (isAction) onAction(item.action, item.actionCommentId)
            }
        }
    }

    private companion object {
        const val TYPE_HEADER = 0
        const val TYPE_COMMENT = 1
        const val TYPE_ACTION = 2
        const val TYPE_STATUS = 3
    }
}

/** Bind dữ liệu bình luận vào row dùng chung cho preview và sheet. */
internal fun bindCommentRow(row: View, comment: CommentItem, onRepliesClick: () -> Unit) {
    val context = row.context
    val avatar = row.findViewById<ChannelAvatarView>(R.id.comment_avatar)
    val author = row.findViewById<TextView>(R.id.comment_author)
    val verified = row.findViewById<ImageView>(R.id.comment_verified)
    val ownerBadge = row.findViewById<TextView>(R.id.comment_owner_badge)
    val hearted = row.findViewById<ImageView>(R.id.comment_hearted)
    val time = row.findViewById<TextView>(R.id.comment_time)
    val text = row.findViewById<TextView>(R.id.comment_text)
    val likes = row.findViewById<TextView>(R.id.comment_likes)
    val replies = row.findViewById<TextView>(R.id.comment_replies)

    avatar.bind(comment.author, comment.avatarUrl)
    author.text = buildString {
        append(comment.author)
        if (comment.isPinned) {
            append(" · ")
            append(context.getString(R.string.player_comment_pinned))
        }
    }
    verified.visibility = if (comment.isVerified) View.VISIBLE else View.GONE
    ownerBadge.visibility = if (comment.isChannelOwner) View.VISIBLE else View.GONE
    hearted.visibility = if (comment.isHeartedByUploader) View.VISIBLE else View.GONE
    time.text = comment.publishedTime
    text.text = comment.text
    likes.text = comment.likeText.ifBlank {
        if (comment.likeCount > 0) comment.likeCount.toString() else ""
    }
    val hasReplies = comment.hasReplies || comment.replyCount > 0
    if (hasReplies) {
        replies.visibility = View.VISIBLE
        replies.text = if (comment.replyCount > 0) {
            context.getString(R.string.player_reply_count, comment.replyCount)
        } else {
            context.getString(R.string.player_reply_show)
        }
        replies.setOnClickListener { onRepliesClick() }
    } else {
        replies.visibility = View.GONE
        replies.setOnClickListener(null)
    }
}
