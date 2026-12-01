# BxB Autofill Compatibility Guide

## 1. Overview
`BxBAutofillService` integrates with the official **Android Autofill Framework** (API 26+) so checkout forms in Chrome, WebViews, and banking/shopping apps can fill stored payment cards securely offline.

## 2. Supported Hints (`AutofillHintClassifier`)
| Slot Role | Standard Android / W3C Hints Recognized | Fallback Label Keywords |
|---|---|---|
| `PAN` (Card Number) | `creditCardNumber`, `cc-number`, `card_number`, `cardnumber` | `"card number"`, `"card no"` |
| `EXPIRY_FULL` | `creditCardExpirationDate`, `cc-exp` | `"expiry"`, `"mm/yy"`, `"exp date"` |
| `EXPIRY_MONTH` | `creditCardExpirationMonth`, `cc-exp-month` | — |
| `EXPIRY_YEAR` | `creditCardExpirationYear`, `cc-exp-year` | — |
| `CVV` (Security Code) | `creditCardSecurityCode`, `cc-csc`, `cvv`, `cvc` | `"cvv"`, `"cvc"`, `"security code"` |

## 3. Security Behavior
1. **Unauthenticated `onFillRequest`**: Never decrypts SQLCipher or Tier 2 secrets. Always emits a single masked dataset locked by an `Authentication` `PendingIntent` (`AutofillAuthActivity`).
2. **Hardware Authentication Gate**: `AutofillAuthActivity` runs under `FLAG_SECURE` + `setHideOverlayWindows(true)`, requiring biometric `CryptoObject` confirmation (and Gate 2 password in Maximum Security Mode).
3. **Ephemeral Unseal Cleanup**: If the main BxB UI was sealed, `AutofillAuthActivity` opens an isolated temporary `VaultRepository` only long enough to populate the selected `Dataset`, immediately closes SQLCipher, and wipes all decrypted `CharArray`/`ByteArray` buffers.
4. **Compatibility Notes**:
   - **Chrome for Android & Chromium WebViews**: Respect `cc-number`, `cc-exp`, `cc-csc` HTML `autocomplete` attributes cleanly. Ensure BxB is selected in *Android Settings → Passwords & accounts → Autofill service*.
   - **Inside BxB itself**: `MainActivity` sets `importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS` so external autofill services never prompt or store BxB's master unlock passwords.
