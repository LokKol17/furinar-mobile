package furinar.biblioteca

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import furinar.nucleo.Ouvida
import furinar.nucleo.Tocada

/**
 * O que é do usuário e o que custa caro refazer. A lista de músicas não fica
 * aqui: ela vem do índice do Android. A coluna
 * `caminho` guarda a chave da [Faixa].
 * Bloqueia: nunca chamar na thread da tela.
 */
class Banco(contexto: Context) : SQLiteOpenHelper(contexto, "furinar.db", null, 4) {
    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE favoritas(caminho TEXT PRIMARY KEY, quando INTEGER NOT NULL) WITHOUT ROWID")
        db.execSQL("CREATE TABLE escutas(caminho TEXT PRIMARY KEY, vezes INTEGER NOT NULL, ultima INTEGER NOT NULL) WITHOUT ROWID")
        db.execSQL("CREATE TABLE playlists(id INTEGER PRIMARY KEY AUTOINCREMENT, nome TEXT NOT NULL)")
        db.execSQL(
            "CREATE TABLE playlist_faixas(playlist INTEGER NOT NULL REFERENCES playlists(id) ON DELETE CASCADE, " +
                "posicao INTEGER NOT NULL, caminho TEXT NOT NULL, PRIMARY KEY(playlist, posicao)) WITHOUT ROWID",
        )
        db.execSQL("CREATE TABLE fila(posicao INTEGER PRIMARY KEY, caminho TEXT NOT NULL, original INTEGER NOT NULL)")
        // `modificada` invalida a medida quando o arquivo muda
        db.execSQL("CREATE TABLE mares(caminho TEXT PRIMARY KEY, modificada INTEGER NOT NULL, pontos BLOB)")
        db.execSQL("CREATE TABLE anos(caminho TEXT PRIMARY KEY, ano INTEGER NOT NULL) WITHOUT ROWID")
        db.execSQL("CREATE TABLE letras(caminho TEXT PRIMARY KEY, texto TEXT, quando INTEGER NOT NULL)")
        onUpgrade(db, 1, 4)
    }

    override fun onUpgrade(db: SQLiteDatabase, antiga: Int, nova: Int) {
        if (antiga < 2) {
            // O que se leu dos vídeos: abrir cada um de novo a cada partida demoraria
            db.execSQL(
                "CREATE TABLE videos(chave TEXT PRIMARY KEY, uri TEXT NOT NULL, titulo TEXT NOT NULL, artista TEXT, " +
                    "duracao INTEGER NOT NULL, modificada INTEGER NOT NULL) WITHOUT ROWID",
            )
        }
        if (antiga < 3) {
            // Escutas que ainda não chegaram ao Last.fm ou ao ListenBrainz
            db.execSQL(
                "CREATE TABLE por_enviar(id INTEGER PRIMARY KEY AUTOINCREMENT, conta TEXT NOT NULL, artista TEXT NOT NULL, " +
                    "titulo TEXT NOT NULL, album TEXT, duracao INTEGER NOT NULL, quando INTEGER NOT NULL)",
            )
        }
        if (antiga < 4) {
            db.execSQL("CREATE TABLE gostos(caminho TEXT PRIMARY KEY, gosto INTEGER NOT NULL) WITHOUT ROWID")
            // Cada escuta, para a retrospectiva; o nome vai junto porque a música pode ser apagada
            db.execSQL(
                "CREATE TABLE historico(quando INTEGER PRIMARY KEY, caminho TEXT NOT NULL, titulo TEXT NOT NULL, " +
                    "artista TEXT, duracao INTEGER NOT NULL)",
            )
        }
    }

    private inline fun <T> ler(sql: String, vararg args: String, linha: (Cursor) -> T): List<T> =
        readableDatabase.rawQuery(sql, args).use { c ->
            buildList(c.count) { while (c.moveToNext()) add(linha(c)) }
        }

    private inline fun transacao(bloco: SQLiteDatabase.() -> Unit) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.bloco()
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Chave e quando foi marcada. */
    fun favoritas(): Map<String, Long> = ler("SELECT caminho, quando FROM favoritas") { it.getString(0) to it.getLong(1) }.toMap()

    fun favoritar(caminho: String, sim: Boolean) {
        if (sim) {
            writableDatabase.execSQL("INSERT OR IGNORE INTO favoritas VALUES(?, ?)", arrayOf<Any>(caminho, System.currentTimeMillis()))
        } else {
            writableDatabase.delete("favoritas", "caminho = ?", arrayOf(caminho))
        }
    }

    /** Junta o que veio de uma cópia ao que já existe: nada daqui se perde, e repetir não soma de novo. */
    fun juntarCopia(
        favoritas: Map<String, Long>, escutas: Map<String, Escuta>, playlists: List<Pair<String, List<String>>>,
        gostos: Map<String, Int>, historico: List<Tocada>,
    ) {
        val tenho = escutas()
        transacao {
            favoritas.forEach { (c, quando) -> execSQL("INSERT OR IGNORE INTO favoritas VALUES(?, ?)", arrayOf<Any>(c, quando)) }
            escutas.forEach { (c, e) ->
                val vezes = maxOf(e.vezes, tenho[c]?.vezes ?: 0)
                val ultima = maxOf(e.ultima, tenho[c]?.ultima ?: 0)
                execSQL("INSERT OR REPLACE INTO escutas VALUES(?, ?, ?)", arrayOf<Any>(c, vezes, ultima))
            }
            gostos.forEach { (c, g) -> execSQL("INSERT OR IGNORE INTO gostos VALUES(?, ?)", arrayOf<Any>(c, g)) }
            historico.forEach { lembrar(it) }
        }
        val existentes = playlists().associateBy { it.nome }
        playlists.forEach { (nome, chaves) ->
            val minha = existentes[nome]
            if (minha == null) definirFaixas(criarPlaylist(nome), chaves)
            else (chaves - minha.chaves.toSet()).takeIf { it.isNotEmpty() }?.let { definirFaixas(minha.id.substringAfter(':').toLong(), minha.chaves + it) }
        }
    }

    fun escutas(): Map<String, Escuta> =
        ler("SELECT caminho, vezes, ultima FROM escutas") { it.getString(0) to Escuta(it.getInt(1), it.getLong(2)) }.toMap()

    fun contar(t: Tocada) = transacao {
        execSQL(
            "INSERT INTO escutas VALUES(?1, 1, ?2) ON CONFLICT(caminho) DO UPDATE SET vezes = vezes + 1, ultima = ?2"
                .takeIf { temUpsert } ?: "INSERT OR REPLACE INTO escutas VALUES(?1, " +
                "COALESCE((SELECT vezes FROM escutas WHERE caminho = ?1), 0) + 1, ?2)",
            arrayOf<Any>(t.chave, t.quando),
        )
        lembrar(t)
    }

    private fun SQLiteDatabase.lembrar(t: Tocada) =
        execSQL("INSERT OR IGNORE INTO historico VALUES(?, ?, ?, ?, ?)", arrayOf<Any?>(t.quando, t.chave, t.titulo, t.artista, t.duracaoMs))

    /** Tudo o que se ouviu desde a 0.7.9, na ordem. */
    fun historico(): List<Tocada> = ler("SELECT quando, caminho, titulo, artista, duracao FROM historico ORDER BY quando") {
        Tocada(it.getLong(0), it.getString(1), it.getString(2), it.getString(3), it.getLong(4))
    }

    fun apagarHistorico() {
        writableDatabase.delete("historico", null, null)
    }

    fun gostos(): Map<String, Int> = ler("SELECT caminho, gosto FROM gostos") { it.getString(0) to it.getInt(1) }.toMap()

    /** 0 = como qualquer outra. */
    fun definirGosto(caminho: String, gosto: Int) {
        if (gosto == 0) writableDatabase.delete("gostos", "caminho = ?", arrayOf(caminho))
        else writableDatabase.execSQL("INSERT OR REPLACE INTO gostos VALUES(?, ?)", arrayOf<Any>(caminho, gosto))
    }

    /** O SQLite só tem `ON CONFLICT DO UPDATE` desde a 3.24 (Android 11). */
    private val temUpsert get() = android.os.Build.VERSION.SDK_INT >= 30

    fun playlists(): List<Playlist> {
        val faixas = ler("SELECT playlist, caminho FROM playlist_faixas ORDER BY playlist, posicao") {
            it.getLong(0) to it.getString(1)
        }.groupBy({ it.first }, { it.second })
        return ler("SELECT id, nome FROM playlists ORDER BY nome COLLATE NOCASE") {
            Playlist("loc:${it.getLong(0)}", it.getString(1), faixas[it.getLong(0)].orEmpty())
        }
    }

    fun criarPlaylist(nome: String): Long =
        writableDatabase.insertOrThrow("playlists", null, ContentValues().apply { put("nome", nome) })

    fun renomearPlaylist(id: Long, nome: String) {
        writableDatabase.update("playlists", ContentValues().apply { put("nome", nome) }, "id = ?", arrayOf("$id"))
    }

    fun apagarPlaylist(id: Long) {
        writableDatabase.delete("playlists", "id = ?", arrayOf("$id"))
    }

    fun definirFaixas(playlist: Long, caminhos: List<String>) = transacao {
        delete("playlist_faixas", "playlist = ?", arrayOf("$playlist"))
        compileStatement("INSERT INTO playlist_faixas VALUES(?, ?, ?)").use { s ->
            caminhos.forEachIndexed { i, c ->
                s.bindLong(1, playlist)
                s.bindLong(2, i.toLong())
                s.bindString(3, c)
                s.executeInsert()
            }
        }
    }

    /** A fila na ordem em que toca, com a posição de cada faixa antes do aleatório. */
    fun fila(): List<Pair<String, Int>> =
        ler("SELECT caminho, original FROM fila ORDER BY posicao") { it.getString(0) to it.getInt(1) }

    fun guardarFila(fila: List<Pair<String, Int>>) = transacao {
        delete("fila", null, null)
        compileStatement("INSERT INTO fila VALUES(?, ?, ?)").use { s ->
            fila.forEachIndexed { i, (caminho, original) ->
                s.bindLong(1, i.toLong())
                s.bindString(2, caminho)
                s.bindLong(3, original.toLong())
                s.executeInsert()
            }
        }
    }

    /** `null` = ainda não medida; vazia = não deu para medir. */
    fun mare(faixa: Faixa): FloatArray? =
        ler("SELECT pontos FROM mares WHERE caminho = ? AND modificada = ?", faixa.chave, "${faixa.versao}") { c ->
            val b = c.getBlob(0) ?: ByteArray(0)
            FloatArray(b.size) { (b[it].toInt() and 255) / 255f }
        }.firstOrNull()

    /** A versão medida de cada uma, com ou sem desenho. */
    fun maresMedidas(): Map<String, Long> = ler("SELECT caminho, modificada FROM mares") { it.getString(0) to it.getLong(1) }.toMap()

    fun guardarMare(faixa: Faixa, pontos: FloatArray) {
        writableDatabase.insertWithOnConflict("mares", null, ContentValues().apply {
            put("caminho", faixa.chave)
            put("modificada", faixa.versao)
            put("pontos", ByteArray(pontos.size) { (pontos[it] * 255).toInt().toByte() })
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** O ano lido do arquivo, pela primeira faixa do álbum; 0 = o arquivo não diz. */
    fun anos(): Map<String, Int> = ler("SELECT caminho, ano FROM anos") { it.getString(0) to it.getInt(1) }.toMap()

    fun guardarAnos(anos: Map<String, Int>) = transacao {
        anos.forEach { (caminho, ano) -> execSQL("INSERT OR REPLACE INTO anos VALUES(?, ?)", arrayOf<Any>(caminho, ano)) }
    }

    /** Os vídeos da última leitura das pastas. */
    fun videos(): List<Faixa> = ler("SELECT chave, uri, titulo, artista, duracao, modificada FROM videos") {
        Faixa(
            chave = it.getString(0), uri = Uri.parse(it.getString(1)), titulo = it.getString(2), artista = it.getString(3),
            album = null, albumChave = it.getString(0), numero = 0, ano = 0, duracaoMs = it.getLong(4),
            adicionada = it.getLong(5) / 1000, modificada = it.getLong(5), video = true,
        )
    }

    fun guardarVideos(videos: List<Faixa>) = transacao {
        delete("videos", null, null)
        videos.forEach { v ->
            execSQL("INSERT INTO videos VALUES(?, ?, ?, ?, ?, ?)", arrayOf<Any?>(v.chave, "${v.uri}", v.titulo, v.artista, v.duracaoMs, v.modificada))
        }
    }

    /** As mais velhas primeiro, com o número de cada uma. */
    fun porEnviar(conta: String): List<Pair<Long, Ouvida>> =
        ler("SELECT id, artista, titulo, album, duracao, quando FROM por_enviar WHERE conta = ? ORDER BY id LIMIT 500", conta) {
            it.getLong(0) to Ouvida(it.getString(1), it.getString(2), it.getString(3), it.getInt(4), it.getLong(5))
        }

    fun guardarPorEnviar(conta: String, o: Ouvida) {
        writableDatabase.execSQL(
            "INSERT INTO por_enviar(conta, artista, titulo, album, duracao, quando) VALUES(?, ?, ?, ?, ?, ?)",
            arrayOf<Any?>(conta, o.artista, o.titulo, o.album, o.duracaoS, o.quandoS),
        )
    }

    fun enviada(id: Long) {
        writableDatabase.delete("por_enviar", "id = ?", arrayOf("$id"))
    }

    fun esquecerPorEnviar(conta: String) {
        writableDatabase.delete("por_enviar", "conta = ?", arrayOf(conta))
    }

    /** Resposta guardada da internet: o texto (`null` = "não tem") e quando foi. */
    fun letra(caminho: String): Pair<String?, Long>? =
        ler("SELECT texto, quando FROM letras WHERE caminho = ?", caminho) { it.getString(0) to it.getLong(1) }.firstOrNull()

    fun guardarLetra(caminho: String, texto: String?) {
        writableDatabase.insertWithOnConflict("letras", null, ContentValues().apply {
            put("caminho", caminho)
            put("texto", texto)
            put("quando", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }
}

/** Muda quando o arquivo muda. */
internal val Faixa.versao get() = if (noCelular) modificada else remota!!.tamanho
