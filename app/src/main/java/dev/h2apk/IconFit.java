package dev.h2apk;

final class IconFit {
    static final String[] NAMES = {"Минимум", "Баланс", "Качество"};
    static final int[] BUDGET = {2048, 4096, Integer.MAX_VALUE};
    static final int[][] LADDER = {
        {144, 80}, {144, 65}, {144, 50}, {128, 50}, {112, 50}, {96, 50}, {96, 35}, {80, 35}, {72, 35}, {64, 30}
    };

    interface Encoder {
        byte[] encode(int size, int quality) throws BuildException;
    }

    static final class Result {
        final byte[] data;
        final int size;
        final int quality;

        Result(byte[] data, int size, int quality) {
            this.data = data;
            this.size = size;
            this.quality = quality;
        }
    }

    private IconFit() {
    }

    static String budgetText(int level) {
        int b = BUDGET[level];
        return b == Integer.MAX_VALUE ? "без ограничения" : "до " + b + " байт";
    }

    static Result fit(Encoder e, int budget, Journal j) throws BuildException {
        j.f("иконка", "бюджет размера: %s", budget == Integer.MAX_VALUE ? "без ограничения" : "до " + budget + " байт");
        Result best = null;
        for (int[] c : LADDER) {
            byte[] b = e.encode(c[0], c[1]);
            boolean fits = b.length <= budget;
            j.f("иконка", "попытка %dx%d px, качество %d: %d байт%s", c[0], c[0], c[1], b.length,
                    fits ? " — укладывается" : " — больше бюджета");
            if (best == null || b.length < best.data.length) {
                best = new Result(b, c[0], c[1]);
            }
            if (fits) {
                return new Result(b, c[0], c[1]);
            }
        }
        j.f("иконка", "в бюджет не уложились, взят самый маленький вариант: %dx%d px, качество %d, %d байт",
                best.size, best.size, best.quality, best.data.length);
        return best;
    }
}
