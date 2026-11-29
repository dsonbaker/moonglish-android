# Regras do R8 para o build de release. As bibliotecas (Compose, PostHog, Navigation 3) trazem as
# próprias regras de consumidor; acrescente aqui só o que o app precisar.

# PostHog: descartar a fila local de eventos ao desligar "Análise de uso" (P24). O app chega à fila
# por reflexão (PostHogEventQueue), então o nome do método precisa sobreviver ao R8.
-keepclassmembers class com.posthog.PostHogStateless {
    protected final com.posthog.internal.PostHogQueueInterface getQueue();
}
