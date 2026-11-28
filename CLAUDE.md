# Moonglish · repositório android

Este repositório faz parte do Moonglish (app de inglês para iOS e Android, backend em Go). O trabalho é orquestrado a partir do hub `moonglish-development` (produto, specs, tickets, design e kits de agentes). Abra o Claude Code no hub para features (`/moonglish-pm-kit:pm`); aqui, só para tarefas pontuais deste repositório.

- Produto e telas: `../moonglish-development/docs/product/` (brief e mapa de telas).
- Regras gerais dos agentes: `../moonglish-development/AGENTS.md`.
- Revisor: este repositório tem `.moonglish/review.yaml`. Tarefa que muda código começa com `task-contract` e termina com `review-loop`.
- Texto de interface: siga `../moonglish-development/docs/brand/voice.md` (sem travessão, nada vago, texto só em arquivo de strings).

## Proibido
<!-- O verificador lê esta seção. Uma regra objetiva por linha. -->
- Editar migração já aplicada (só no repo database).
- Aplicar migração em ambiente compartilhado (só humano; o agente prepara o runbook).
- Segredo, token ou chave no código.
