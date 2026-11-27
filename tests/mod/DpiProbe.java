package mod;

public final class DpiProbe {
    public static void main(String[] args)throws Exception {
        // No application window is created. Inspect the bundled Java 8 graphics pipeline.
        java.awt.Toolkit.getDefaultToolkit();
        Class<?> flags=Class.forName("sun.java2d.windows.WindowsFlags");
        java.lang.reflect.Field field=flags.getDeclaredField("setHighDPIAware");field.setAccessible(true);
        boolean aware=field.getBoolean(null);
        System.out.println("Java "+System.getProperty("java.version")+"; sun.java2d.dpiaware="+System.getProperty("sun.java2d.dpiaware")+"; native setHighDPIAware="+aware);
        if(args.length>0 && aware!=Boolean.parseBoolean(args[0]))throw new AssertionError("Unexpected native DPI awareness");
        System.exit(0);
    }
}
