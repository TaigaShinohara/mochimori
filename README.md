# もち守り (MochiMori)

「何もしなくても、電池が持つ」を目指す、静かな自動節電アプリ（Android）。

残量30%以下では、許可を得て画面の明るさと消灯時間を必要な分だけ下げます。
充電・残量回復・自動節電の解除で、アプリが変更した設定を復元します。
設定変更の許可がない間は復元を保留し、再び許可されると復元を試みます。

ホームでは実際の残量と画面設定の状態を確認できます。
ジオラマの炎や小物は節電チェックの状態を表し、実際の発熱は温度とともに表示します。

- パッケージ名: `com.taigashinohara.mochimori`
- 権限: 画面設定の変更、通知、振動、再起動後の確認を再開するための起動完了通知
- 背景での確認は約15分間隔です。端末の省電力制御により遅れることがあります。
- 画面設定の復元記録、電池履歴、通知の送信済み記録はクラウドバックアップと機種間転送の対象外です。ユーザーが選んだルールは対象に含まれます。

## ドキュメント

- 設計: [files/DESIGN.md](files/DESIGN.md)
- アート方針: [docs/ART_DIRECTION.md](docs/ART_DIRECTION.md)
- UIカタログ: [docs/UI_CATALOG.md](docs/UI_CATALOG.md)
- 各種レビュー記録: [docs/](docs/)

## ビルド

通常の Android 開発環境でビルドできます（依存解決は google() / mavenCentral()、Gradle 8.9 + JDK 21 で確認）。

```sh
gradle :app:assembleRelease
```

署名鍵はリポジトリに含まれていません。リリースビルドには自分のキーストアを
`.local/signing.properties` に用意してください（形式は `app/build.gradle.kts` 参照）。

## ライセンス

MIT License
