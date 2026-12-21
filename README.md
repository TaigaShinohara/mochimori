# もち守り (MochiMori)

「何もしなくても、電池が持つ」を目指す、静かな自動節電アプリ（Android）。

残量30%以下では、許可を得て画面の明るさと消灯時間を必要な分だけ下げます。
充電・残量回復・自動節電の解除で、アプリが変更した設定を復元します。
設定変更の許可がない間は復元を保留し、再び許可されると復元を試みます。

ホームでは実際の残量と画面設定の状態を確認できます。
端末のライト設定では森の水車、ダーク設定では星空の天文台を表示します。
電池の窓の水位は残量、表情や液体の色は充電や節電チェックの状態を表します。実際の発熱は温度とともに表示します。

- パッケージ名: `com.taigashinohara.mochimori`
- 権限: 画面設定の変更、通知、振動、再起動後の確認を再開するための起動完了通知。アプリ別の使用時間を見る場合だけ、使用状況へのアクセスが必要です。
- 背景での確認は約15分間隔です。端末の省電力制御により遅れることがあります。
- 画面設定の復元記録、電池履歴、通知の送信済み記録はクラウドバックアップと機種間転送の対象外です。ユーザーが選んだルールは対象に含まれます。

## ドキュメント

- 設計: [files/DESIGN.md](files/DESIGN.md)
- アート方針: [docs/ART_DIRECTION.md](docs/ART_DIRECTION.md)
- [0.4.19 リリース前確認](docs/RELEASE_0.4.19.md)
- [ストア掲載文案と撮影手順](docs/STORE_JA.md)
- UIカタログ: [docs/UI_CATALOG.md](docs/UI_CATALOG.md)
- 各種レビュー記録: [docs/](docs/)

## ビルド

通常の Android 開発環境でビルドできます（依存解決は google() / mavenCentral()、Gradle 8.9 + JDK 21 で確認）。

```sh
gradle :app:assembleRelease
```

リリース版はR8でコードとリソースを縮小します。Kotlin 2.4のメタデータに対応するため、ルートの `build.gradle.kts` でR8のバージョンを指定しています。

## Android署名

debug と release はもち守り専用の鍵で署名します。ビルド時に証明書の SHA-256 を照合し、鍵がない場合や一致しない場合は停止します。

- 1Password: `AI - Mochimori - Android署名` 保管庫の `mochimori / Android署名 / 現役`（項目 ID: `3n7qxjcnxvvjp6onraajplzgce`）
- 証明書 SHA-256: `4704296c16d11c68ada58f78c22b37300caec6c4f343c94803c906e2bceb6e0a`
- ローカル配置: `.local/mochimori.keystore` と `.local/signing.properties`

別の環境では 1Password の同じ項目から `keystore` を復元し、`credential` を `storePassword` と `keyPassword`、`keyAlias` を `keyAlias` として権限を限定した properties ファイルに設定します。秘密値をログや Git に出さないでください。以前の共通デバッグ鍵で入れたアプリには上書きできません。

## ライセンス

MIT License
