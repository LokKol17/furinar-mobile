package furinar.servidor

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import furinar.nucleo.FaixaRemota
import furinar.nucleo.PlaylistRemota
import furinar.nucleo.lerGeneros
import org.json.JSONArray

/** Um arquivo do servidor guardado no celular, inteiro ou pela metade. */
data class Guardada(
    /** Bytes do arquivo inteiro, ou -1 se ainda não se sabe. */
    val total: Long,
    val completa: Boolean,
    /** Baixada a pedido: não sai para dar lugar a outra. */
    val fixada: Boolean,
    val ultima: Long,
)

/** Uma mudança feita no celular que ainda não chegou ao servidor. */
class Envio(val numero: Long, val tipo: Tipo, val dados: List<String>) {
    enum class Tipo { FAVORITAR, DESFAVORITAR, ESCUTA, PLAYLIST_POR, PLAYLIST_TIRAR, PLAYLIST_NOME, PLAYLIST_APAGAR, PLAYLIST_ORDEM }
}

/**
 * A cópia da biblioteca do servidor. Um arquivo à parte: fica fora do backup, e
 * sair da conta é apagar tudo daqui. Bloqueia.
 */
class BancoServidor(contexto: Context) : SQLiteOpenHelper(contexto, "servidor.db", null, 2) {
    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE faixas(id TEXT PRIMARY KEY, titulo TEXT NOT NULL, artista TEXT, album TEXT, album_id TEXT, " +
                "numero INTEGER NOT NULL, ano INTEGER NOT NULL, duracao INTEGER NOT NULL, adicionada INTEGER NOT NULL, " +
                "ganho REAL, tamanho INTEGER NOT NULL, sufixo TEXT NOT NULL, capa TEXT, generos TEXT) WITHOUT ROWID",
        )
        db.execSQL("CREATE TABLE estrelas(id TEXT PRIMARY KEY, quando INTEGER NOT NULL) WITHOUT ROWID")
        db.execSQL("CREATE TABLE playlists(id TEXT PRIMARY KEY, nome TEXT NOT NULL, so_leitura INTEGER NOT NULL) WITHOUT ROWID")
        db.execSQL("CREATE TABLE playlist_faixas(playlist TEXT NOT NULL, posicao INTEGER NOT NULL, id TEXT NOT NULL, PRIMARY KEY(playlist, posicao)) WITHOUT ROWID")
        db.execSQL("CREATE TABLE arquivos(id TEXT PRIMARY KEY, total INTEGER NOT NULL, completa INTEGER NOT NULL, fixada INTEGER NOT NULL, ultima INTEGER NOT NULL) WITHOUT ROWID")
        db.execSQL("CREATE TABLE envios(numero INTEGER PRIMARY KEY AUTOINCREMENT, tipo TEXT NOT NULL, dados TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, antiga: Int, nova: Int) {
        // Vazia até a próxima busca no servidor
        if (antiga < 2) db.execSQL("ALTER TABLE faixas ADD COLUMN generos TEXT")
    }

    private inline fun <T> ler(sql: String, vararg args: String, linha: (Cursor) -> T): List<T> =
        readableDatabase.rawQuery(sql, args).use { c -> buildList(c.count) { while (c.moveToNext()) add(linha(c)) } }

    private inline fun transacao(bloco: SQLiteDatabase.() -> Unit) {
        val db = writableDatabase
        db.beginTransactionNonExclusive()
        try {
            db.bloco()
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun faixas(): List<FaixaRemota> = ler(
        "SELECT id, titulo, artista, album, album_id, numero, ano, duracao, adicionada, ganho, tamanho, sufixo, capa, generos FROM faixas",
    ) { c ->
        FaixaRemota(
            c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getInt(5), c.getInt(6), c.getInt(7),
            c.getLong(8), if (c.isNull(9)) null else c.getFloat(9), c.getLong(10), c.getString(11), c.getString(12), lerGeneros(c.getString(13)),
        )
    }

    fun trocarFaixas(faixas: List<FaixaRemota>) = transacao {
        delete("faixas", null, null)
        compileStatement("INSERT OR REPLACE INTO faixas VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)").use { s ->
            for (f in faixas) {
                s.clearBindings()
                s.bindString(1, f.id)
                s.bindString(2, f.titulo)
                f.artista?.let { s.bindString(3, it) }
                f.album?.let { s.bindString(4, it) }
                f.albumId?.let { s.bindString(5, it) }
                s.bindLong(6, f.numero.toLong())
                s.bindLong(7, f.ano.toLong())
                s.bindLong(8, f.duracaoS.toLong())
                s.bindLong(9, f.adicionada)
                f.ganho?.let { s.bindDouble(10, it.toDouble()) }
                s.bindLong(11, f.tamanho)
                s.bindString(12, f.sufixo)
                f.capa?.let { s.bindString(13, it) }
                if (f.generos.isNotEmpty()) s.bindString(14, f.generos.joinToString(";"))
                s.executeInsert()
            }
        }
    }

    fun estrelas(): Map<String, Long> = ler("SELECT id, quando FROM estrelas") { it.getString(0) to it.getLong(1) }.toMap()

    fun trocarEstrelas(estrelas: Map<String, Long>) = transacao {
        delete("estrelas", null, null)
        estrelas.forEach { (id, quando) -> execSQL("INSERT INTO estrelas VALUES(?, ?)", arrayOf<Any>(id, quando)) }
    }

    fun estrela(id: String, sim: Boolean) {
        if (sim) writableDatabase.execSQL("INSERT OR IGNORE INTO estrelas VALUES(?, ?)", arrayOf<Any>(id, System.currentTimeMillis()))
        else writableDatabase.delete("estrelas", "id = ?", arrayOf(id))
    }

    fun playlists(): List<PlaylistRemota> {
        val faixas = ler("SELECT playlist, id FROM playlist_faixas ORDER BY playlist, posicao") { it.getString(0) to it.getString(1) }
            .groupBy({ it.first }, { it.second })
        return ler("SELECT id, nome, so_leitura FROM playlists") {
            PlaylistRemota(it.getString(0), it.getString(1), it.getInt(2) != 0, faixas[it.getString(0)].orEmpty())
        }
    }

    fun trocarPlaylists(playlists: List<PlaylistRemota>) = transacao {
        delete("playlists", null, null)
        delete("playlist_faixas", null, null)
        playlists.forEach { por(it) }
    }

    fun guardarPlaylist(p: PlaylistRemota) = transacao {
        delete("playlist_faixas", "playlist = ?", arrayOf(p.id))
        por(p)
    }

    private fun SQLiteDatabase.por(p: PlaylistRemota) {
        execSQL("INSERT OR REPLACE INTO playlists VALUES(?, ?, ?)", arrayOf<Any>(p.id, p.nome, if (p.soLeitura) 1 else 0))
        compileStatement("INSERT INTO playlist_faixas VALUES(?, ?, ?)").use { s ->
            p.faixas.forEachIndexed { i, id ->
                s.bindString(1, p.id)
                s.bindLong(2, i.toLong())
                s.bindString(3, id)
                s.executeInsert()
            }
        }
    }

    fun apagarPlaylist(id: String) = transacao {
        delete("playlists", "id = ?", arrayOf(id))
        delete("playlist_faixas", "playlist = ?", arrayOf(id))
    }

    fun arquivos(): Map<String, Guardada> =
        ler("SELECT id, total, completa, fixada, ultima FROM arquivos") { it.getString(0) to guardada(it, 1) }.toMap()

    fun arquivo(id: String): Guardada? =
        ler("SELECT total, completa, fixada, ultima FROM arquivos WHERE id = ?", id) { guardada(it, 0) }.firstOrNull()

    private fun guardada(c: Cursor, i: Int) = Guardada(c.getLong(i), c.getInt(i + 1) != 0, c.getInt(i + 2) != 0, c.getLong(i + 3))

    fun guardarArquivos(arquivos: Map<String, Guardada>) = transacao {
        arquivos.forEach { (id, g) ->
            execSQL("INSERT OR REPLACE INTO arquivos VALUES(?,?,?,?,?)", arrayOf<Any>(id, g.total, if (g.completa) 1 else 0, if (g.fixada) 1 else 0, g.ultima))
        }
    }

    fun esquecerArquivos(ids: Collection<String>) = transacao { ids.forEach { delete("arquivos", "id = ?", arrayOf(it)) } }

    fun enfileirar(tipo: Envio.Tipo, dados: List<String>) {
        writableDatabase.insertOrThrow("envios", null, ContentValues().apply {
            put("tipo", tipo.name)
            put("dados", JSONArray(dados).toString())
        })
    }

    fun primeiroEnvio(): Envio? = ler("SELECT numero, tipo, dados FROM envios ORDER BY numero LIMIT 1") { c ->
        val dados = JSONArray(c.getString(2))
        Envio(c.getLong(0), Envio.Tipo.valueOf(c.getString(1)), List(dados.length()) { dados.getString(it) })
    }.firstOrNull()

    fun esquecerEnvio(numero: Long) {
        writableDatabase.delete("envios", "numero = ?", arrayOf("$numero"))
    }

    fun apagarTudo() = transacao {
        listOf("faixas", "estrelas", "playlists", "playlist_faixas", "arquivos", "envios").forEach { delete(it, null, null) }
    }
}
