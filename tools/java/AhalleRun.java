// SPDX-License-Identifier: GPL-2.0-only
import java.util.Arrays;

/** Entry point on the phone (app_process): runs one of the AHALLE tools or apktool. */
public final class AhalleRun {
    public static void main(String[] a) {
        int code = 1;
        try {
            if (a.length == 0) throw new IllegalArgumentException("usage: AhalleRun locate|finalize|patch|align|apktool ARGS...");
            // Android's runtime leaves these unset; apktool reads them.
            System.setProperty("os.name", "Linux");
            System.setProperty("os.arch", "aarch64");
            System.setProperty("sun.arch.data.model", "64");
            String tmp = System.getenv("AHALLE_TMP");
            if (tmp != null) {
                System.setProperty("java.io.tmpdir", tmp);
                System.setProperty("user.home", tmp);
            }
            String[] rest = Arrays.copyOfRange(a, 1, a.length);
            switch (a[0]) {
                case "locate": AhalleLocate.main(rest); break;
                case "finalize": AhalleFinalize.main(rest); break;
                case "patch": AhallePatch.main(rest); break;
                case "align": AhalleZipAlign.main(rest); break;
                case "apktool": Class.forName("brut.apktool.Main").getMethod("main", String[].class).invoke(null, (Object) rest); break;
                default: throw new IllegalArgumentException("unknown tool " + a[0]);
            }
            code = 0;
        } catch (java.lang.reflect.InvocationTargetException e) {
            e.getCause().printStackTrace();
        } catch (Throwable t) {
            System.err.println("ahalle-tools: " + t);
        }
        System.out.flush();
        System.err.flush();
        System.exit(code);
    }
}
