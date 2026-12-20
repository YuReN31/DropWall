# DropWall

Papel de parede animado para Android, no estilo do app do reel:

- escolha uma foto
- pinte a área que deve balançar (pincel, borracha, inverter, limpar)
- ajuste tamanho do pincel, força do balanço e firmeza
- aplique como papel de parede animado
- incline o celular: efeito 3D de profundidade (parallax)
- toque ou sacuda: a área pintada balança

Kotlin puro, sem bibliotecas externas. Android 7.0+ (API 24).

## Como gerar o APK (sem Android Studio)

1. Crie um repositório no GitHub e envie esta pasta inteira (inclusive `.github/`).
2. No GitHub, abra a aba **Actions** e rode **Build APK** (ele também roda sozinho a cada push).
3. Quando terminar, abra a execução e baixe o artefato **DropWall-debug-apk**.
4. Extraia o zip, copie `app-debug.apk` para o celular e instale (permita "instalar apps desconhecidos").

## Como gerar com Android Studio

Abra a pasta no Android Studio, espere o Sync e use **Build > Build APK(s)**.

## Como usar

1. Abra o DropWall e toque em **Escolher foto**.
2. Pinte a parte que deve mexer (cabelo, roupa, folhas, etc.).
3. Toque em **Aplicar papel de parede** e confirme na tela do sistema.

## Estrutura

- `DropWallService.kt`: o papel de parede animado (malha deformável, sensores, toque)
- `EditorActivity.kt`: editor de máscara
- `MainActivity.kt`: escolher e importar a foto
