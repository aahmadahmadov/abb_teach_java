---
name: user-facing-messages
description: How to write the texts a client can see (ErrorCode messages, Bean Validation messages, i18n bundles messages*.properties in az/en/ru) so they are clear, helpful and native in each language. Load before adding or changing any key in messages*.properties, any ErrorCode, any validation message, or when reviewing them.
---

# Writing user-facing messages (az / en / ru)

A message is the only thing the person sees when something goes wrong. It must tell them **what happened**, **with which value**, and **what to do next**, in words a non-developer understands, and it must sound like it was written by a native speaker of that language, not translated word by word.

## 1. The shape of a good message

`<what happened, with the concrete value>. <what to do now>.`

- One or two short sentences, normally under 160 characters.
- Put the concrete value in: account number, amount, field limit, allowed values. Use the ErrorCode args (`{0}`, `{1}`). If a helpful message needs a value the code does not pass yet (e.g. current balance, list of allowed sort fields), **add the argument in the code** (ErrorCode call site + test), do not fall back to a vague text.
- The second sentence is the way out: check the number, sign in again, try again in a few minutes, use one of these values. Leave it out only when there is truly nothing the person can do.
- Write from the person's side: "Hesabınızda kifayət qədər vəsait yoxdur", not "Balans yoxlaması uğursuz oldu".

## 2. Never in a message

- Internal names: service names (`account-ms`), class/enum/table/column names, `null`, `entity`, `constraint`, `enum`, `body`, `JSON parse`, `circuit breaker`, stack traces, SQL, HTTP status numbers. Say "hesab xidməti", "göndərilən məlumat", "sorğu".
- Generic labels as the whole message: "Validasiya xətası", "Xəta baş verdi", "Error", "Invalid request".
- Blame or alarm: no "Siz səhv etdiniz", no "!", no "XƏTA:" prefix, no capital-letter shouting.
- Promises the code cannot guarantee ("Hesabınızdan pul çıxılmayıb" after a timeout: the debit may have happened).
- Security leaks: login failures stay ambiguous ("Email və ya şifrə yanlışdır", never "bu email yoxdur"); a 403 never says who owns the resource; a 500 never shows the exception text.
- Bean Validation EL like `${validatedValue}` (EL injection risk and echoes raw input). Use `{min}`, `{max}`, `{value}`, `{integer}`, `{fraction}` only.

## 3. Tone per language

All three bundles carry the same meaning, but each is written **from the meaning, natively**, not translated from another bundle.

**Azerbaijani (messages.properties)**: polite "siz" form, verb at the end, everyday words. Prefer "daxil olun" over "login edin", "sahəni doldurun" over "sahə mütləqdir", "yenidən cəhd edin" over "təkrar sorğu göndərin". Avoid Russian/English calques ("validasiya", "body", "parametr göndərilməyib" when "... göstərilməyib" is meant). Use real letters ə ş ç ğ ı ö ü. Quotes: plain `"..."`, no «».

**English (messages_en.properties)**: plain, active voice, sentence case, "you". Short verbs: "Sign in again", "Check the number". No contractions and no apostrophes: write "could not", "does not" (see section 5).

**Russian (messages_ru.properties)**: polite "вы" (lowercase), imperative for the action ("Проверьте номер", "Войдите снова"). Build sentences so placeholders do not need case agreement: "Счёт с номером {0} не найден", not "Не найден {0}". Use ё where it belongs (счёт, ещё, истёк).

## 4. Examples (before -> after)

| key | before (az) | after az | after en | after ru |
|---|---|---|---|---|
| error.validation | Validasiya xətası | Bəzi sahələr düzgün doldurulmayıb. Aşağıdakı sahələri düzəldib yenidən göndərin. | Some fields are not filled in correctly. Fix the fields listed below and try again. | Некоторые поля заполнены неверно. Исправьте поля из списка ниже и отправьте запрос ещё раз. |
| error.request.malformed | Sorğunun body-si oxuna bilmədi (yanlış JSON və ya enum dəyəri) | Göndərilən məlumatı oxumaq mümkün olmadı. JSON-un düzgün yazıldığını və hər sahənin icazə verilən dəyər aldığını yoxlayın. | We could not read the request. Check that the JSON is valid and every field has an allowed value. | Не удалось прочитать запрос. Проверьте, что JSON составлен правильно и у каждого поля допустимое значение. |
| error.account.notFound | Hesab tapılmadı: {0} | {0} nömrəli hesab tapılmadı. Hesab nömrəsini yoxlayıb yenidən cəhd edin. | We could not find an account with number {0}. Check the number and try again. | Счёт с номером {0} не найден. Проверьте номер и попробуйте ещё раз. |
| error.account.insufficientBalance | Hesabda kifayət qədər vəsait yoxdur: {0} | {0} hesabında kifayət qədər vəsait yoxdur: balans {1}, ödəniş məbləği {2}. Daha kiçik məbləğ göndərin və ya hesabı artırın. | Account {0} does not have enough funds: the balance is {1}, the payment is {2}. Send a smaller amount or top up the account. | На счёте {0} недостаточно средств: баланс {1}, сумма платежа {2}. Укажите меньшую сумму или пополните счёт. |
| error.payment.currencyMismatch | Valyuta uyğun gəlmir: hesab {0}, sorğu {1} | Ödənişin valyutası ({1}) hesabın valyutası ({0}) ilə eyni olmalıdır. Ödənişi {0} ilə göndərin. | The payment currency ({1}) must match the account currency ({0}). Send the payment in {0}. | Валюта платежа ({1}) должна совпадать с валютой счёта ({0}). Отправьте платёж в {0}. |
| error.auth.tokenExpired | Tokenin müddəti bitib. Yenidən daxil olun. | Sessiyanızın vaxtı bitib. Yenidən daxil olun. | Your session has expired. Sign in again. | Срок действия сессии истёк. Войдите снова. |
| error.account.serviceUnreachable | account-ms ilə əlaqə yoxdur | Hesab xidməti hazırda cavab vermir, ona görə ödəniş icra olunmadı. Bir neçə dəqiqədən sonra yenidən cəhd edin. | The account service is not responding right now, so the payment was not processed. Try again in a few minutes. | Сервис счетов сейчас не отвечает, поэтому платёж не выполнен. Попробуйте ещё раз через несколько минут. |
| error.internal | Daxili server xətası baş verdi | Gözlənilməz xəta baş verdi. Bir az sonra yenidən cəhd edin; problem təkrarlansa, dəstəyə cavabdakı X-Request-Id dəyərini göndərin. | Something went wrong on our side. Try again later; if it keeps happening, send support the X-Request-Id from the response. | Произошла непредвиденная ошибка. Попробуйте позже; если ошибка повторится, отправьте в поддержку значение X-Request-Id из ответа. |
| validation.required | Bu sahə mütləqdir | Bu sahəni doldurun. | This field is required. | Заполните это поле. |
| validation.size.max | Ən çox {max} simvol ola bilər | Ən çox {max} simvol yazmaq olar. | Use {max} characters or fewer. | Не больше {max} символов. |
| validation.email | Email formatı yanlışdır | Email ünvanını düzgün yazın, məsələn: ad@example.com. | Enter a valid email address, for example name@example.com. | Введите корректный email, например name@example.com. |

Validation messages are shown next to the field (the field name is the key in `errors`), so they describe the rule for that field and do not repeat the field name unless the key is field-specific (`validation.accountNumber.pattern`: "Hesab nömrəsi AZ ilə başlamalı və ardınca 16 rəqəm gəlməlidir, məsələn: AZ0000000000000001.").

## 5. Technical rules (Spring MessageSource + MessageFormat)

- No apostrophes in any bundle (write "could not", not "couldn't"). Spring runs a message through `java.text.MessageFormat` only when it has arguments (`spring.messages.always-use-message-format` is false by default) and Bean Validation messages are interpolated by Hibernate, not MessageFormat. So `'` is swallowed in some messages and `''` shows up doubled in others; avoiding the character is the only rule that is safe everywhere.
- Same key set and the same placeholders (`{0}`, `{1}` ...) in all three bundles. Argument order comes from the ErrorCode call; all languages use it, even if the sentence order differs.
- Numbers and money: pass them already formatted as the API shows them (e.g. `120.00 AZN`), do not let MessageFormat localize them (`{1}` with a String arg, not a raw BigDecimal) so az/en/ru show the same value.
- Files are UTF-8 (`spring.messages.encoding: UTF-8`); never escape letters as `ə`.
- No comments in bundles.

## 6. Checklist before you finish

1. Every new/changed key exists in messages.properties, messages_en.properties, messages_ru.properties with the same placeholders (`MessageBundlesTest` must pass).
2. Each message names what happened, carries the concrete value, and says what to do next (or there is truly nothing to do).
3. No internal names, no jargon, no blame, no security leak, no promise the code cannot keep.
4. Read each language aloud: would a native speaker write it like that in a banking app? If it sounds translated, rewrite it from the meaning.
5. Tests assert ErrorCode/status, never the text (see java-project-conventions); if you added ErrorCode args, update the call site tests.
