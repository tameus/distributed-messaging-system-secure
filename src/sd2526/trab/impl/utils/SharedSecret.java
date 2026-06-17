package sd2526.trab.impl.utils;

public class SharedSecret {
    public static String VALUE = "sd2526-secret-68195-68433";
    public static final String HEADER = "X-ADMIN-SECRET";

    public static void init(String[] args) {
        for (int i = 0; i < args.length - 1; i++) {
            if ("-secret".equals(args[i])) {
                VALUE = args[i + 1];
                return;
            }
        }
    }
}