package furinar

import furinar.biblioteca.Biblioteca
import furinar.biblioteca.Faixa
import furinar.servidor.Servidor

/** Quem fica sabendo do que foi ouvido. */
class Escutas(
    private val biblioteca: Biblioteca,
    private val servidor: Servidor,
    private val preferencias: Preferencias,
    private val contas: Contas,
) {
    fun comecou(faixa: Faixa) {
        contas.comecou(faixa)
        if (faixa.remota != null && preferencias.avisarServidor.valor) servidor.tocando(faixa.remota.id)
    }

    /** Ouvida até a metade, ou por 4 minutos. [inicioMs]: quando começou. */
    fun ouviu(faixa: Faixa, inicioMs: Long) {
        biblioteca.contar(faixa)
        contas.ouviu(faixa, inicioMs)
        if (faixa.remota != null && preferencias.avisarServidor.valor) servidor.escutou(faixa.remota.id, inicioMs)
    }
}
