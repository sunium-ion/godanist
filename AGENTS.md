# AGENTS.md

Godanist リポジトリで作業するエージェント向けの開発ガイドです。

## プロジェクト概要

- **アプリ**: Godanist — GODAN 配列を中心とした Android 向け完全オフライン日本語・英語入力キーボード（IME）
- **構成**: Kotlin の単一 `:app` モジュール（旧 `:godan_keyboard` は `:app` へ統合済み）
- **変換エンジン**: Mozc（JNI）+ SudachiDict
- **対象 SDK**: `minSdk 26` / `compileSdk 37` / `targetSdk 37` / Java 17

## ビルド・テストコマンド

```bash
# ユニットテスト（純 JVM JUnit4、returnDefaultValues = true、Robolectric 不使用）
./gradlew :app:testDebugUnitTest

# Debug APK ビルド
./gradlew assembleDebug

# Release APK ビルド（R8 / ProGuard 有効）
./gradlew assembleRelease
```

> `:godan_keyboard` モジュールは廃止済みのため、ユニットテストは `:app:testDebugUnitTest` のみ実行します。

## 主なパッケージ構成

`app/src/main/java/io/github/suniumion/godanist/`

- `ime/` — `GodanistImeService` と各コントローラ（レイヤー管理・外観・コマンドルーティング・エディタ同期・予測調停・インライン自動入力・選択編集・フィードバック等）
- `ui/` — `CandidateBarView`、`CandidateRowPacker`、候補リストアダプタ
- `mozc/` — `MozcSessionManager`、スナップショット変換、次単語予測・ユーザー辞書ストア
- `keyboard/` — GODAN / 12キーフリック / QWERTY / 記号 / テンキー / テキスト編集の各キーボードビュー
- `clipboard/` — クリップボード履歴ストア、カードビュー、IME 内編集ポップアップ
- `prediction/` — オフライン英単語予測・学習
- `otp/` — 通知リスナーとメモリ上の一時 OTP ストア
- `extract/` — URL・メール・電話番号・認証コード抽出
- `settings/` — 設定画面、ユーザー辞書画面、外観プレビュー、バックアップ／復元
- `theme/` — Gboard 風カラーパレット（Material You / ライト / ダーク）とフォント解決

## 設計・セキュリティ原則

- **完全オフライン設計**: `INTERNET` 権限を持たず、`android:allowBackup="false"` を維持する。
- **Fail-closed なプライバシー保護**: パスワード欄・`IME_FLAG_NO_PERSONALIZED_LEARNING`・一時シークレットモード・IME 非表示中は、クリップボード保存・学習・次単語遷移記録・OTP 候補表示を行わない。
- **非同期レースと API レベルの安全性**: Mozc JNI 呼び出しや `InlineSuggestion.inflate()` などの非同期処理は世代カウンタで古い結果を破棄し、API 30+ の `InlineContentView` / `SurfaceControl` 等は `Build.VERSION.SDK_INT` ガードと `@RequiresApi` を徹底する。

## Git コミット・プッシュ運用

- 変更は機能・バグ修正・テスト・ドキュメントなど意味のある単位ごとに **適宜分割して commit** する。
- コミットメッセージは既存の Conventional Commits 形式に合わせる（例: `fix(ime): ...`、`feat(...): ...`、`refactor(...): ...`、`test(...): ...`、`docs: ...`）。
- コミット前に `./gradlew :app:testDebugUnitTest` でユニットテストが通ることを確認する。
- 作業完了後は `git status` と差分・対象ブランチを確認したうえで **リモートへ `git push`** する。
