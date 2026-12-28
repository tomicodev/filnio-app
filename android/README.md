# FILNIO for Android

© 2026 TOMICO

端末内のファイル、Android の文書プロバイダーから選んだフォルダー、SMB・SFTP・FTP・FTPS の接続先を扱うファイルマネージャーです。Android 8.0（API 26）以上が対象です。アプリ ID は `app.filnio.android`、Java の名前空間は `local.filehub.android` です。

## 必要な環境

| 項目 | 動作確認に使用した構成 |
| --- | --- |
| JDK | 21 |
| Gradle | 8.13 |
| Android Gradle Plugin | 8.10.1（プロジェクトで指定済み） |
| Android SDK | Platform 36、Build Tools 35.0.0 と 36.0.0 |
| Python | 3.11（ライセンスの照合用） |

JDK の場所を `JAVA_HOME`、Android SDK の場所を `ANDROID_HOME` に設定してください。Gradle は別途インストールし、`gradle --version` で使用する JVM とバージョンを確認します。Gradle Wrapper は同梱していません。初回は Google Maven、Maven Central、Gradle Plugin Portal 等からの依存関係の取得が必要です。[Android Gradle Plugin 8.10 の互換性情報](https://developer.android.com/build/releases/past-releases/agp-8-10-0-release-notes) も参照してください。

以下はリポジトリ直下から `android` に移動して実行します。

## 開発用のビルドとテスト

```sh
cd android
gradle :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest
python -B tools/test_android_notices.py
```

| 出力 | パス |
| --- | --- |
| 開発用 APK | `app/build/outputs/apk/debug/app-debug.apk` |
| 端末試験用 APK | `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` |
| ユニットテストのレポート | `app/build/reports/tests/testDebugUnitTest/index.html` |

上のコマンドはユニットテストを実行し、端末試験用 APK を組み立てます。端末へのインストールや端末上での試験は行いません。開発用 APK は Android の標準デバッグ署名を使います。公式版とは署名が異なるため、動作確認には別のエミュレーターをお使いください。既存のアプリを削除すると端末に保存した設定や未退避のファイルが失われる場合があります。

`test-workspace.py` はエミュレーターに試験用データを書き込む任意の統合テストです。実行には使い捨ての英語設定エミュレーター、両方のデバッグ APK、必要なストレージとメディアの権限、ADB、Python の `pyftpdlib` が必要です。詳細はスクリプト先頭にあります。

## 未署名のリリースビルド

公開用の署名鍵は不要です。`FILNIO_ANDROID_KEYSTORE` が未設定の環境で、同じ `android` ディレクトリから実行してください。

```sh
gradle :app:assembleRelease :app:bundleRelease
python -B tools/android_notices.py --check --apk app/build/outputs/apk/release/app-release-unsigned.apk
```

未署名 APK は `app/build/outputs/apk/release/app-release-unsigned.apk`、Android App Bundle は `app/build/outputs/bundle/release/app-release.aab` に出力されます。ビルド設定は署名用の環境変数がある場合に限り外部の署名設定を読み取ります。鍵、パスワード、マシン固有のパスはリポジトリに保存しないでください。インストールや配布に使用する APK には [Android のアプリ署名](https://developer.android.com/studio/publish/app-signing) が必要です。

## ライセンスと同梱文書

- TOMICO が作成したソースコード、テスト、ビルドスクリプトには、別途表示のあるものを除き [Mozilla Public License 2.0](../LICENSE) を適用します。FILNIO の名称、ロゴ、アプリアイコンなどのブランド素材は別扱いです。[Android 版のライセンス表示](LICENSE.txt) を確認してください。
- [同梱ライセンス](app/src/main/assets/licenses/) と [検証用の原文](tools/licenses/) は各権利者の条件に従います。SMB 接続に使用している [jcifs-ng 2.1.10](https://github.com/AgNO3/jcifs-ng/tree/jcifs-ng-2.1.10) のライセンス、ソース、再リンクに関する案内も [LICENSE.txt](LICENSE.txt) にあります。
- `android_notices.py` は Gradle のローカルキャッシュから依存関係を取得して照合します。先にリリースビルドを完了してください。Gradle を自動検出できない環境では `--gradle` で実行ファイルを指定できます。依存関係を変更した場合は、ライセンス条件を確認してから `python -B tools/android_notices.py --write` で再生成し、差分を確認してビルドと照合を繰り返します。

### 依存関係のメタデータが不足している場合

Gradle のキャッシュに JAR や AAR だけが残っていると、ビルドに成功しても検証時に `Missing or ambiguous POM` と表示される場合があります。ネットワークに接続した環境で、次の順にキャッシュを更新してから再検査してください。

```sh
gradle --refresh-dependencies :app:assembleRelease
python -B tools/android_notices.py --check --apk app/build/outputs/apk/release/app-release-unsigned.apk
```

それでも解消しない場合は、エラーに表示された依存関係のバージョンと Maven の取得元を確認してください。
