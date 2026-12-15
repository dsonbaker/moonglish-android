package com.moonglish.app.data.reminder

import com.moonglish.app.MoonglishApplication

/**
 * O app dos testes do lembrete (`@Config(application = ReminderTestApplication::class)`): igual ao
 * [MoonglishApplication], menos o lembrete de verdade ligado na subida. Cada teste põe o seu lembrete, com
 * relógio falso e arquivo em memória (os recebedores do manifesto usam o que estiver em
 * [MoonglishApplication.reminder]). Assim a leitura do arquivo de verdade, que o DataStore faz fora da thread
 * principal, não corre por baixo do teste nem sobra para o seguinte, e nenhum teste espera por ela em tempo
 * real.
 */
class ReminderTestApplication : MoonglishApplication() {
    override fun startReminder(reminder: ReminderRepository) = Unit
}
