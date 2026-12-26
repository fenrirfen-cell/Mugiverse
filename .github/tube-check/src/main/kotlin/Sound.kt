import org.schabi.newpipe.extractor.ServiceList.SoundCloud
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.kiosk.KioskInfo
import java.io.File
fun sound(a: Array<String>) {
    val out = StringBuilder()
    File(a[0]).readLines().filter { it.isNotBlank() }.forEach { line ->
        val (title, artist, secs) = line.split("\t")
        val t0 = System.currentTimeMillis()
        runCatching { SearchInfo.getInfo(SoundCloud, SoundCloud.searchQHFactory.fromQuery("$title $artist", listOf("tracks"), "")).relatedItems.filterIsInstance<StreamInfoItem>() }
            .onFailure { println("CTL sc failed $title: ${it.toString().take(120)}") }
            .getOrDefault(emptyList()).take(10).forEach { out.append(listOf(title, artist, secs, System.currentTimeMillis() - t0, it.url, it.name, it.uploaderName, it.duration, it.isUploaderVerified, it.contentAvailability).joinToString("\t")).append("\n") }
        Thread.sleep(400)
    }
    File("/tmp/sc.tsv").writeText(out.toString())
}
