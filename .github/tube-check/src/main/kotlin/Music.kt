import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList.YouTube
import org.schabi.newpipe.extractor.downloader.*
import org.schabi.newpipe.extractor.localization.*
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.File
import java.net.*
private object Fetch : Downloader() {
    override fun execute(request: Request): Response {
        val c = URI(request.url()).toURL().openConnection() as HttpURLConnection
        c.requestMethod = request.httpMethod(); c.connectTimeout = 20_000; c.readTimeout = 30_000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0")
        request.headers().forEach { (n, vs) -> vs.forEachIndexed { i, v -> if (i == 0) c.setRequestProperty(n, v) else c.addRequestProperty(n, v) } }
        request.dataToSend()?.let { b -> c.doOutput = true; c.outputStream.use { it.write(b) } }
        val code = c.responseCode
        val t = (if (code >= 400) c.errorStream else c.inputStream)?.use { it.readBytes().decodeToString() }.orEmpty()
        return Response(code, c.responseMessage.orEmpty(), c.headerFields.filterKeys { it != null }, t, c.url.toString())
    }
}
fun main(a: Array<String>) {
    NewPipe.init(Fetch, Localization("en", "US"), ContentCountry("US"))
    sound(a); return
    val out = StringBuilder()
    File(a[0]).readLines().filter { it.isNotBlank() }.forEach { line ->
        val (title, artist, secs) = line.split("\t")
        val t0 = System.currentTimeMillis()
        val r = runCatching { SearchInfo.getInfo(YouTube, YouTube.searchQHFactory.fromQuery("$title $artist", listOf("music_songs"), "")).relatedItems.filterIsInstance<StreamInfoItem>() }
        val ms = System.currentTimeMillis() - t0
        r.exceptionOrNull()?.let { println("search failed $title: $it") }
        r.getOrDefault(emptyList()).take(6).forEach { out.append(listOf(title, artist, secs, ms, it.url.substringAfter("v="), it.name, it.uploaderName, it.duration).joinToString("\t")).append("\n") }
        Thread.sleep(250)
    }
    File(a[1]).writeText(out.toString())
    fun list(what: String, url: String) = println("list $what: " + runCatching { val i = org.schabi.newpipe.extractor.playlist.PlaylistInfo.getInfo(YouTube, url); i.name + " / " + i.relatedItems.size + " / " + i.relatedItems.take(4).joinToString { x -> x.name + " - " + x.uploaderName } }.getOrElse { it.toString().take(160) })
    for (id in listOf("PL4fGSI1pDJn6O1LS0XSdF3RyO0Rq_LDeI", "PL4fGSI1pDJn5rWitrRWFKdm-ulaFiIyoK", "PL4fGSI1pDJn6puJdseH2Rt9sMvt9E2M4i")) list("chart $id", "https://www.youtube.com/playlist?list=$id")
    out.lines().filter { it.isNotBlank() }.distinctBy { it.substringBefore("\t") }.take(4).forEach { val id = it.split("\t")[4]; list("mix after ${it.substringBefore("\t")}", "https://www.youtube.com/watch?v=$id&list=RD$id") ; list("music mix", "https://www.youtube.com/watch?v=$id&list=RDAMVM$id") }
    YouTube.kioskList.availableKiosks.forEach { k -> println("list $k: " + runCatching { val e = YouTube.kioskList.getExtractorById(k, null); e.fetchPage(); e.initialPage.items.size }.getOrElse { it.toString().take(140) }) }
    out.lines().filter { it.isNotBlank() }.distinctBy { it.substringBefore("\t") }.take(6).forEach { val id = it.split("\t")[4]; println("direct stream $id: " + runCatching { StreamInfo.getInfo(YouTube, "https://www.youtube.com/watch?v=$id").audioStreams.size.toString() + " sounds" }.getOrElse { e -> e.toString().take(140) }) }
}
