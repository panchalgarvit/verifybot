package com.rainy.verify.util;

/**
 * Prints a true-color RGB gradient ASCII watermark ("RAINY") directly to the server console only.
 */
public final class ConsoleBanner {

    private static final String RESET = "\u001B[0m";
    private static final String BOLD = "\u001B[1m";

    private static final String[] ART = {
        "██████╗  █████╗ ██╗███╗   ██╗██╗   ██╗",
        "██╔══██╗██╔══██╗██║████╗  ██║╚██╗ ██╔╝",
        "██████╔╝███████║██║██╔██╗ ██║ ╚████╔╝ ",
        "██╔══██╗██╔══██║██║██║╚██╗██║  ╚██╔╝  ",
        "██║  ██║██║  ██║██║██║ ╚████║   ██║   ",
        "╚═╝  ╚═╝╚═╝  ╚═╝╚═╝╚═╝  ╚═══╝   ╚═╝   "
    };

    // Cool rain gradient stops: electric cyan -> sky blue -> indigo -> soft violet
    private static final int[][] STOPS = {
        {0, 245, 255},   // #00F5FF
        {56, 189, 248},  // #38BDF8
        {99, 102, 241},  // #6366F1
        {168, 85, 247}   // #A855F7
    };

    private ConsoleBanner() {}

    public static void print(String version) {
        StringBuilder out = new StringBuilder();
        out.append('\n');

        int maxWidth = 0;
        for (String line : ART) {
            if (line.length() > maxWidth) {
                maxWidth = line.length();
            }
        }

        for (int row = 0; row < ART.length; row++) {
            String line = ART[row];
            out.append("  ").append(BOLD);
            for (int col = 0; col < line.length(); col++) {
                char ch = line.charAt(col);
                if (ch == ' ') {
                    out.append(' ');
                    continue;
                }
                // Diagonal gradient sweep across columns with slight vertical shift
                double t = (col + row * 1.4) / (double) Math.max(1, maxWidth + ART.length * 1.4);
                int[] rgb = sampleGradient(Math.min(1.0, Math.max(0.0, t)));
                out.append("\u001B[38;2;")
                   .append(rgb[0]).append(';')
                   .append(rgb[1]).append(';')
                   .append(rgb[2]).append('m')
                   .append(ch);
            }
            out.append(RESET).append('\n');
        }

        out.append("  ")
           .append("\u001B[38;2;56;189;248m")
           .append("RainyVerify v").append(version)
           .append("\u001B[38;2;148;163;184m")
           .append("  •  Paper 26.3  •  Discord Link Bot")
           .append(RESET)
           .append('\n')
           .append("  ")
           .append("\u001B[38;2;168;85;247m")
           .append("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
           .append(RESET)
           .append('\n');

        // Direct stdout ensures the watermark stays strictly in the server console
        // and renders cleanly without log-prefix clutter on every ASCII line.
        System.out.print(out);
        System.out.flush();
    }

    private static int[] sampleGradient(double t) {
        int segments = STOPS.length - 1;
        double scaled = t * segments;
        int idx = Math.min(segments - 1, (int) Math.floor(scaled));
        double localT = scaled - idx;

        int[] a = STOPS[idx];
        int[] b = STOPS[idx + 1];

        return new int[] {
            lerp(a[0], b[0], localT),
            lerp(a[1], b[1], localT),
            lerp(a[2], b[2], localT)
        };
    }

    private static int lerp(int a, int b, double t) {
        return (int) Math.round(a + (b - a) * t);
    }
}
