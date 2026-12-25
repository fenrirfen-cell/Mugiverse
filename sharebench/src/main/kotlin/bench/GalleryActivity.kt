package bench
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
class GalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = intent.getIntExtra("page", 0)
        requestedOrientation = if (page <= 2 || page == 8) 0 else 1
        setContent { com.mugiverse.community.share.ShareGallery.Page(if (page == 8) 4 else page) }
    }
}
