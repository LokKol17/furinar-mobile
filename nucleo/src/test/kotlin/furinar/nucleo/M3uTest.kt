package furinar.nucleo

import kotlin.test.Test
import kotlin.test.assertEquals

class M3uTest {
    @Test fun `le nomes, tempos e caminhos`() {
        val l = lerM3u("\uFEFF#EXTM3U\r\n#EXTINF:204,Marina - Maré\r\nMar\\02 Maré.flac\r\n\r\n#PLAYLIST:x\n/m/a.mp3\nfile:///m/b%20c+d.mp3\n#EXTINF:-1,\n./e.ogg\n")
        assertEquals(
            listOf(
                EntradaM3u("Mar/02 Maré.flac", "Marina - Maré", 204), EntradaM3u("/m/a.mp3", null, 0),
                EntradaM3u("/m/b c+d.mp3", null, 0), EntradaM3u("./e.ogg", null, 0),
            ),
            l,
        )
    }

    @Test fun `acha pelo fim do caminho e, em duvida, pelo nome`() {
        val caminhos = listOf("/storage/emulated/0/Music/Mar/01 Intro.mp3", "/storage/emulated/0/Music/Sol/01 Intro.mp3", "/sd/x/So Uma.mp3", null)
        val fichas = listOf(
            Ficha("Intro", "Marina", "Mar", 60_000), Ficha("Intro", "Sol Nascente", "Sol", 90_000),
            Ficha("Só Uma", null, null, 100_000), Ficha("Longe", "Marina", "Rede", 200_000),
        )
        fun achar(caminho: String, nome: String? = null, s: Int = 0) = acharDoM3u(listOf(EntradaM3u(caminho, nome, s)), caminhos, fichas).single()
        assertEquals(1, achar("D:/Musicas/Sol/01 Intro.mp3"))
        assertEquals(0, achar("../mar/01 intro.MP3"))
        assertEquals(1, achar("01 Intro.mp3", "Sol Nascente - Intro", 91))
        // Duas iguais e nada que desempate: melhor nenhuma que a errada
        assertEquals(-1, achar("01 Intro.mp3"))
        assertEquals(2, achar("/outro/lugar/So Uma.mp3"))
        assertEquals(-1, achar("/outro/lugar/So Uma.mp3", null, 300))
        assertEquals(3, achar("/remoto/longe.flac", "marina - LONGE", 199))
        assertEquals(-1, achar("/remoto/longe.flac", "Marina - Longe", 260))
    }
}
