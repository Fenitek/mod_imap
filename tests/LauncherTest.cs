using System;
using System.Reflection;
using System.Runtime.InteropServices;

internal static class LauncherTest
{
    [DllImport("shell32.dll", SetLastError = true)]
    private static extern IntPtr CommandLineToArgvW([MarshalAs(UnmanagedType.LPWStr)] string command, out int count);
    [DllImport("kernel32.dll")]
    private static extern IntPtr LocalFree(IntPtr pointer);

    private static int Main(string[] args)
    {
        var assembly = Assembly.LoadFrom(args[0]);
        var quote = assembly.GetType("Launcher").GetMethod("Quote", BindingFlags.NonPublic | BindingFlags.Static);
        string[] cases = { "", "mappa.imm", @"C:\Program Files\ThinkBuzan\", @"C:\Mappe e appunti\prova & esempio.imm", "mappa con \"virgolette\"", "C:\\percorso\\\\\"fine", "C:\\Mappe\\è 漢字.imm" };
        foreach (string value in cases)
        {
            string quoted = (string)quote.Invoke(null, new object[] { value });
            int count;
            IntPtr argv = CommandLineToArgvW("javaw.exe " + quoted, out count);
            if (argv == IntPtr.Zero) throw new Exception("Windows argument parsing failed");
            try
            {
                if (count != 2 || Marshal.PtrToStringUni(Marshal.ReadIntPtr(argv, IntPtr.Size)) != value)
                    throw new Exception("Argument round trip failed: " + value);
            }
            finally { LocalFree(argv); }
        }
        Console.WriteLine("PASS launcher quoting: 7 Windows parser round trips, including spaces, quotes, Unicode and trailing backslashes");
        return 0;
    }
}
