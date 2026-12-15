package com.moonglish.app

import com.moonglish.app.data.progress.DailyProgressSource
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A abertura do app: a primeira Activity na frente neste processo (decisão do PM no 04f). O processo que o
 * sistema sobe sem Activity (alarme do lembrete, celular reiniciado, hora ou fuso mudados) não é abertura:
 * não busca o progresso, não envia o fuso, não decide o aviso da abertura nem liga as filas de envio.
 *
 * Na abertura ([onActivityCreated], uma vez por processo), a meta lê o que ficou guardado e começa a
 * conversar com o servidor ([DailyProgressSource.start]) antes de as filas ([queues]) começarem a enviar:
 * a fila de conclusões avisa a meta de cada conclusão confirmada.
 *
 * Toda abertura e toda saída da tela redesenham o widget da tela inicial ([widget]).
 */
class AppOpening(
    private val progress: DailyProgressSource,
    /** Redesenha o widget da tela inicial (S-41) com os dados do aparelho. */
    private val widget: () -> Unit = {},
    private val queues: () -> Unit,
) {
    private val opened = AtomicBoolean(false)

    /** A primeira Activity já abriu neste processo. */
    val isOpen: Boolean get() = opened.get()

    fun onActivityCreated() {
        // O widget acompanha cada abertura, não só a primeira do processo (spec do widget, H4).
        widget()
        if (!opened.compareAndSet(false, true)) return
        progress.start()
        queues()
    }

    /**
     * O app saiu da frente (o aluno volta à tela inicial): o widget mostra o que mudou com o app aberto, como o
     * teste de nível concluído. Sem widget na tela, não faz nada.
     */
    fun onActivityStopped() {
        widget()
    }
}
