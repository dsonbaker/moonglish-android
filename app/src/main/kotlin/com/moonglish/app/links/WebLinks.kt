package com.moonglish.app.links

import com.moonglish.app.data.config.AppConfig

/** Uma página web da configuração, do jeito que a tela precisa (P-D2). */
sealed interface WebLink {
    /** A configuração chegou e o endereço é `null`: o item some. */
    data object Hidden : WebLink

    /**
     * O app nunca recebeu a configuração (primeira abertura sem rede): o item aparece e, no toque, a tela avisa que
     * não deu para abrir (`web_unavailable`) e busca de novo.
     */
    data object NotLoaded : WebLink

    data class Ready(
        val url: String,
    ) : WebLink {
        override fun toString(): String = "Ready(<endereço oculto>)"
    }
}

/**
 * As páginas web que Conta, Sobre e Ajuda abrem na S-29. A Política tem um endereço do build ([fallbackPrivacyPolicyUrl])
 * para a primeira abertura sem configuração: o link dela já existia antes da configuração do servidor (D6). Com a
 * configuração recebida, vale só o servidor, e `null` esconde o item.
 */
data class WebLinks(
    val privacyPolicy: WebLink,
    val terms: WebLink,
    val contentRemoval: WebLink,
    val faq: WebLink,
) {
    /** O endereço da Política para o consentimento (S-40), que sempre leva o link: o do servidor ou o do build. */
    fun privacyPolicyUrlOr(fallback: String): String = (privacyPolicy as? WebLink.Ready)?.url ?: fallback

    companion object {
        fun from(
            config: AppConfig?,
            fallbackPrivacyPolicyUrl: String,
        ): WebLinks {
            if (config == null) {
                val privacy =
                    fallbackPrivacyPolicyUrl
                        .takeIf { it.startsWith("https://", ignoreCase = true) }
                        ?.let(WebLink::Ready) ?: WebLink.NotLoaded
                return WebLinks(
                    privacyPolicy = privacy,
                    terms = WebLink.NotLoaded,
                    contentRemoval = WebLink.NotLoaded,
                    faq = WebLink.NotLoaded,
                )
            }
            return WebLinks(
                privacyPolicy = config.privacyPolicyUrl.toLink(),
                terms = config.termsUrl.toLink(),
                contentRemoval = config.contentRemovalUrl.toLink(),
                faq = config.faqUrl.toLink(),
            )
        }

        private fun String?.toLink(): WebLink = this?.let(WebLink::Ready) ?: WebLink.Hidden
    }
}
