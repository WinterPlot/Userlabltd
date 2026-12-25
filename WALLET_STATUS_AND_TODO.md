# MudaPay Crypto Wallet: status and what is still missing (version 3)

NOT ready for real money. Nothing has been compiled or run against a real blockchain yet.

## 1. Scope now
- Built-in non-custodial wallet, **BNB Chain only**: BNB and USDT (BEP20). Keys exist only on the phone.
- **Tron is switched OFF** (replaced by USDT BEP20). Its code is dormant; to switch it on again: re-add the 3 entries in `Pinned` (`WalletCrypto.kt`) and set `wallet_tron_enabled` to 1 on the admin Wallet page.

## 2. Files
Server (`MudaPay_SERVER_wallet_v3.zip`): new `wallet_lib.php`, `api/v1/lib_wallet.php`, `admin_wallet.php`, `db/rpc_config.php(.example)`, `WALLET_SETUP.md`; edited `api/v1/index.php`, `admin.php`, `db.sql`, `README_SERVER.md`, `README_API.md`, `db/knowledge/mudapay_knowledge.md`; plus `wallet_tests/`. Tron is off by default on the server too.

## 3. What was checked
PHP syntax OK, 50 PHP tests pass, Python copy of the key/signing logic passes known vectors (BNB Chain address of the Hardhat test phrase, amount conversion; the Tron checks cover dormant code). A reviewer read the three wallet Kotlin files (no blockers); its 5 fixes are applied. Bracket counts balance in all changed Kotlin files. **None of this is a compile.**

## 4. Still missing / must be done by you (in this order)
1. **Run the GitHub Actions build.** Expect compile errors; send them to me. The most likely trouble spots:
   - `WalletCrypto.kt`: the web3j version `org.web3j:crypto:4.8.7-android` is unconfirmed (change the version if Maven says it is missing).
2. **Release (R8) build test**: create/restore a wallet on the release APK (the BIP-39 word list is a resource inside web3j).
3. **Deploy the server files**, add your own BNB Chain RPC key in `db/rpc_config.php` (see `WALLET_SETUP.md`), open admin > Wallet > "Test connection", turn the wallet and BNB Chain on. Optional: `MP_WALLET_BSC_EXPLORER_API` for incoming history.
4. **Real-money test with very small amounts (mainnet only)**:
   - Create a wallet, write the 12 words, pass the backup check; confirm screenshots are blocked on the phrase screens.
   - Restore the same words (second phone or after removing the wallet) and in Trust Wallet/MetaMask: the same BNB Chain address must appear.
   - Receive about 1 USDT (BEP20) and a little BNB for fees; send 0.5 USDT and a small BNB amount to another wallet you own; check BscScan.
   - Failure cases: wrong address, no BNB for the fee, airplane mode during send, cancelling the fingerprint prompt.
   - Test on one Android 6 to 10 phone and one Android 11+ phone.

## 5. Not built / known limits
- No Tron (switched off), no sending TRX.
- No testnet mode, no USD values, no reminder to back up, no ownership proof for the registered address.
- On Android 6 to 10 the built-in wallet key is not locked to the screen lock by hardware; only the app's fingerprint/PIN prompt guards it (Android 11+ is hardware-enforced).

## 6. Risks
- Lost phrase = lost money; MudaPay cannot recover it. Check the Terms wording and crypto/Play Store rules for your countries with a lawyer.
- The zips contain your existing credentials; keep them private. `db/rpc_config.php` has placeholders only.


## v4 additions (design upgrade) — NOT COMPILED, NOT TESTED
App: backup reminder banner (until the 12 words are confirmed; "I will check my backup later" on create, confirm on Backup page),
USD total + per-asset USD, hide-balance toggle, transaction status screen (Pending/Confirmed/Failed + hash + View on BscScan,
polls GET /wallet/tx), send confirmation bottom sheet (bold address, first/last 6 highlighted, fee in BNB + USD, total),
"Add BNB for fees" warning, address book (paste / scan QR / save / pick, stored on the phone per account), bigger receive QR with
New file: WalletExtras.kt. ScanPay.kt: CameraScanner and ScanOverlay are now public (reused to scan an address).
and the AppKit.setDelegate line if it does not compile) or pasted by the member, then POST /wallet/track and the status screen opens.
Server: GET /wallet/balances now also returns "prices" {BNB, USDT} (display only, from the Market cache); new POST /wallet/track
{asset, txid, from, to, amount}. Both unlinted here (no PHP available): run php -l on api/v1/lib_wallet.php and index.php.
