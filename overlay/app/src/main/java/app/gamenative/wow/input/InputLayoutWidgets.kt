package app.gamenative.wow.input

import android.content.Context
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

@Composable
internal fun InputLayoutRow(layout: SavedInputLayout, role: InputRole, detail: String?, onManage: () -> Unit, onPick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).focusRow(onClick = onPick).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            InputLayoutThumbnail(layout, role)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(layout.name, style = MaterialTheme.typography.titleMedium)
                Text(detail ?: "${layout.elements.size} elements",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        PadTextButton(onClick = onManage, modifier = Modifier.testTag("layout-manage-${layout.id}")) {
            Text("⋮", style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
internal fun InputLayoutThumbnail(layout: SavedInputLayout, role: InputRole) {
    AndroidView(
        factory = { InputLayoutPreviewView(it) },
        modifier = Modifier.width(112.dp).height(76.dp).testTag("layout-preview-${layout.id}"),
        update = { it.update(layout) },
    )
}

internal class InputLayoutPreviewView(context: Context) : View(context) {
    private val renderer = InputSurfaceView(context)
    private var sourceHeight = 563

    fun update(layout: SavedInputLayout) {
        sourceHeight = 563
        renderer.updateCustomLayout(layout.elements)
        renderer.updateStyle(layout.style.copy(opacity = 100))
        renderer.measure(MeasureSpec.makeMeasureSpec(1000, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(sourceHeight, MeasureSpec.EXACTLY))
        renderer.layout(0, 0, 1000, sourceHeight)
        contentDescription = layout.name
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.clipRect(0, 0, width, height)
        canvas.drawColor(android.graphics.Color.rgb(10, 11, 13))
        val scale = minOf(width / 1000f, height / sourceHeight.toFloat())
        canvas.translate((width - 1000 * scale) / 2, (height - sourceHeight * scale) / 2)
        canvas.scale(scale, scale)
        renderer.draw(canvas)
        canvas.restore()
    }
}
