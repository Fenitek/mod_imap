using System;
using System.Reflection;

/** Calls the launcher's own TrySend: args = launcher exe, istanza.txt path, map paths to forward. */
internal static class LauncherForwardTest
{
    private static int Main(string[] args)
    {
        var assembly = Assembly.LoadFrom(args[0]);
        var send = assembly.GetType("Launcher").GetMethod("TrySend", BindingFlags.NonPublic | BindingFlags.Static);
        var paths = new string[args.Length - 2];
        Array.Copy(args, 2, paths, 0, paths.Length);
        bool sent = (bool)send.Invoke(null, new object[] { args[1], paths });
        Console.WriteLine(sent ? "SENT" : "NOT SENT");
        return sent ? 0 : 1;
    }
}
