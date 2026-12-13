# KKL Astra – leitor de parâmetros OBD (K-Line) para Android

App para ler RPM, temperatura, velocidade e TPS de um **Astra 99** usando um cabo **KKL (FT232RL + LM393)** ligado ao celular por cabo OTG.

O celular acessa o chip FTDI pela biblioteca `usb-serial-for-android` (modo USB Host). **Não é preciso instalar driver** no Android: os arquivos `ftdibus.inf` / `ftd2xx.h` são só para Windows.

## Gerar o APK no GitHub
1. Crie um repositório no GitHub e envie **todos** os arquivos deste projeto (inclusive a pasta `.github`).
2. Abra a aba **Actions**. O workflow **Build APK** roda sozinho a cada push (ou clique em *Run workflow*).
3. Quando terminar (3–6 min), abra a execução e baixe o artefato **KKL-Astra-apk** (um .zip com o `app-debug.apk`).
4. Opcional: crie uma tag `v1.0` e o APK também aparece em **Releases**.

## Usar no carro
1. Cabo KKL no conector OBD do Astra e, com o adaptador OTG, no celular.
2. Ignição ligada (motor desligado no primeiro teste).
3. Abra o app e toque em **Conectar (5-baud)**. Aceite a permissão USB.
4. Se não conectar, teste **Conectar (fast init)**. Copie o texto do log (é selecionável) para diagnóstico.
