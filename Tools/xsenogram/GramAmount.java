package org.telegram.messenger;

import java.math.BigDecimal;

/** Exact internal GRAM amounts: the server ledger stores integer nanograms. */
public final class GramAmount {
    private GramAmount() {}
    public static String canonical(String raw) {
        if (raw == null || raw.length() > 30 || !raw.trim().matches("[0-9]+([.,][0-9]{1,9})?")) {
            throw new IllegalArgumentException("Введите сумму с точностью до 9 знаков");
        }
        BigDecimal amount = new BigDecimal(raw.trim().replace(',', '.'));
        long nanos;
        try { nanos = amount.movePointRight(9).longValueExact(); }
        catch (ArithmeticException e) { throw new IllegalArgumentException("Слишком большая сумма"); }
        if (nanos <= 0) throw new IllegalArgumentException("Сумма должна быть больше нуля");
        return amount.stripTrailingZeros().toPlainString();
    }
    public static String recipient(String raw) {
        if (raw == null) throw new IllegalArgumentException("Укажите получателя");
        String value = raw.trim();
        if (value.matches("[1-9][0-9]{0,18}")) {
            try { Long.parseLong(value); return value; }
            catch (NumberFormatException e) { throw new IllegalArgumentException("Некорректный ID"); }
        }
        value = value.startsWith("@") ? value.substring(1) : value;
        if (!value.matches("[A-Za-z0-9_]{1,32}")) throw new IllegalArgumentException("Укажите @username или ID");
        return "@" + value;
    }
}
