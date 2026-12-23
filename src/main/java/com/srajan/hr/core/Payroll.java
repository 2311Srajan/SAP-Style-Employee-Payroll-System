package com.srajan.hr.core;

/**
 * Simplified payroll for sample data: HRA is 40% of basic, the special allowance is 30% of basic,
 * and employee PF is 12% of basic with basic capped at 15,000. Income tax and other deductions are left out.
 */
public final class Payroll {
    private static final long PF_WAGE_CAP = 15_000;

    private Payroll() {
    }

    public record Payslip(long basic, long hra, long special, long gross, int lossOfPayDays, long lossOfPay, long pf,
                          long net) {
    }

    public static Payslip payslip(long basic, int lossOfPayDays) {
        if (basic <= 0) throw new IllegalArgumentException("basic must be positive");
        if (lossOfPayDays < 0 || lossOfPayDays > 30) throw new IllegalArgumentException("loss of pay days must be 0 to 30");
        long hra = percent(basic, 40);
        long special = percent(basic, 30);
        long gross = basic + hra + special;
        long lossOfPay = Math.round(gross * lossOfPayDays / 30.0);
        long paidBasic = basic - Math.round(basic * lossOfPayDays / 30.0);
        long pf = percent(Math.min(paidBasic, PF_WAGE_CAP), 12);
        return new Payslip(basic, hra, special, gross, lossOfPayDays, lossOfPay, pf, gross - lossOfPay - pf);
    }

    private static long percent(long amount, int percent) {
        return Math.round(amount * percent / 100.0);
    }

    /** Indian digit grouping: 1234567 becomes ₹12,34,567. */
    public static String rupees(long amount) {
        String s = Long.toString(amount);
        if (s.length() <= 3) return "₹" + s;
        String head = s.substring(0, s.length() - 3).replaceAll("(?<=\\d)(?=(\\d\\d)+$)", ",");
        return "₹" + head + "," + s.substring(s.length() - 3);
    }
}
