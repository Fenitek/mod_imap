using System;
using System.Diagnostics;
using System.IO;
using System.Management;
using System.Net.Sockets;
using System.Reflection;
using System.Text;
using System.Threading;
using System.Windows.Forms;
using System.Globalization;

internal static class Launcher
{
    private const string Install = @"C:\Program Files (x86)\ThinkBuzan\iMindMap 10";

    [STAThread]
    private static int Main(string[] args)
    {
        bool created;
        string baseDir = Path.GetDirectoryName(Assembly.GetExecutingAssembly().Location);
        using (var mutex = new Mutex(true, @"Local\iMindMap10ModLauncher", out created))
        {
            // Another launcher owns the running mod: hand it the maps, like the original single-instance exe.
            if (!created)
            {
                int forwarded = Forward(baseDir, args, mutex);
                if (forwarded >= 0) return forwarded;
            }
            try
            {
                return Launch(baseDir, args);
            }
            catch (Exception error)
            {
                return Show("Impossibile avviare iMindMap Mod.\n\n" + error.Message);
            }
            finally { mutex.ReleaseMutex(); }
        }
    }

    private static int Launch(string baseDir, string[] args)
    {
        string java = Path.Combine(Install, @"jre\bin\javaw.exe");
        string agent = Path.Combine(baseDir, "imindmap-mod.jar");
        if (!File.Exists(java) || !File.Exists(agent))
            return Show("Non trovo iMindMap 10 oppure imindmap-mod.jar. Mantieni il file di avvio nella cartella della mod.");
        if (Process.GetProcessesByName("iMindMap 10").Length > 0)
            return Show("Salva le mappe e chiudi iMindMap 10, poi riapri questo collegamento per attivare la mod.");
        using (var search = new ManagementObjectSearcher(
            "SELECT Name,CommandLine FROM Win32_Process WHERE Name='javaw.exe' OR Name='java.exe'"))
        using (var results = search.Get())
            foreach (ManagementObject process in results)
                using (process)
                {
                    string commandLine = Convert.ToString(process["CommandLine"]);
                    if (commandLine.IndexOf("com.buzanonline.chaos.launcher.EntryPoint", StringComparison.OrdinalIgnoreCase) >= 0)
                        return Show("iMindMap e gia in esecuzione. Salva e chiudilo prima di avviare la mod.");
                }
        string cp = Path.Combine(Install, @"bin\launcher.jar") + ";" +
                    Path.Combine(Install, @"lib\jdom.jar") + ";" +
                    Path.Combine(Install, @"lib\jide-common.jar") + ";" +
                    Path.Combine(Install, @"lib\org.eclipse.osgi_3.5.0.v20090520.jar");
        double scale=2.0;
        string settings=Path.Combine(baseDir,"scala-ui.txt");
        if(File.Exists(settings)){
            string value=File.ReadAllText(settings).Trim().Replace(',','.');
            if(!Double.TryParse(value,NumberStyles.Float,CultureInfo.InvariantCulture,out scale) || Double.IsNaN(scale) || Double.IsInfinity(scale) || scale<1 || scale>3)
                return Show("In scala-ui.txt inserisci un moltiplicatore da 1.0 a 3.0, ad esempio 2.0 per il 200%.");
        }
        // Actual app geometry is multiplied in Java, independently of desktop DPI scaling.
        var command = new StringBuilder("-Xmx768M -Dsun.java2d.dpiaware=true ");
        command.Append("-Dimindmap.uiScale=").Append(scale.ToString(CultureInfo.InvariantCulture)).Append(' ');
        string captionSettings = Path.Combine(baseDir, "barra-windows.txt");
        if (File.Exists(captionSettings))
        {
            bool useWindowsCaption;
            if (!bool.TryParse(File.ReadAllText(captionSettings).Trim(), out useWindowsCaption))
                return Show("In barra-windows.txt inserisci true oppure false.");
            if (!useWindowsCaption) command.Append("-Dimindmap.windowsCaption=false ");
        }
        command.Append(Quote("-javaagent:" + agent)).Append(' ');
        command.Append(Quote("-Dosgi.logfile=" + Path.Combine(baseDir, "osgi.log"))).Append(' ');
        command.Append("-Declipse.log.backup.max=3 -Declipse.log.size.max=250 -cp ");
        command.Append(Quote(cp)).Append(" com.buzanonline.chaos.launcher.EntryPoint");
        foreach (string arg in args) command.Append(' ').Append(Quote(arg));
        var info = new ProcessStartInfo(java, command.ToString());
        info.WorkingDirectory = Install;
        info.UseShellExecute = false;
        info.CreateNoWindow = true;
        info.WindowStyle = ProcessWindowStyle.Normal;
        using (var process = Process.Start(info))
        {
            process.WaitForExit();
            if (process.ExitCode != 0) return Show("iMindMap si e chiuso con un errore. Controlla mod.log e osgi.log nella cartella della mod. Puoi riaprire il programma dal collegamento originale.");
        }
        return 0;
    }

    /**
     * Sends the file paths to the running mod (istanza.txt holds its loopback port and token) and
     * returns the exit code. Returns -1 if the running mod closed meanwhile and this launcher now owns
     * the mutex: the caller then starts the mod itself with these files.
     */
    private static int Forward(string baseDir, string[] args, Mutex mutex)
    {
        string file = Path.Combine(baseDir, "istanza.txt");
        DateTime deadline = DateTime.UtcNow.AddMinutes(3);
        while (DateTime.UtcNow < deadline)
        {
            if (TrySend(file, args)) return 0;
            try { if (mutex.WaitOne(500)) return -1; }
            catch (AbandonedMutexException) { return -1; }
        }
        return Show("iMindMap Mod e gia aperto ma non risponde: non e stato possibile " +
                    (args.Length == 0 ? "portare in primo piano la finestra." :
                     args.Length == 1 ? "aprire il file nella finestra esistente." : "aprire i file nella finestra esistente."));
    }

    internal static bool TrySend(string file, string[] args)
    {
        try
        {
            if (!File.Exists(file)) return false;
            string[] parts = File.ReadAllText(file).Trim().Split(' ');
            int port;
            if (parts.Length != 2 || !int.TryParse(parts[0], out port)) return false;
            using (var client = new TcpClient())
            {
                IAsyncResult connecting = client.BeginConnect("127.0.0.1", port, null, null);
                if (!connecting.AsyncWaitHandle.WaitOne(2000)) return false;
                client.EndConnect(connecting);
                client.ReceiveTimeout = 10000;
                var stream = client.GetStream();
                var message = new StringBuilder(parts[1]).Append("\r\n");
                foreach (string arg in args) message.Append(Path.GetFullPath(arg)).Append("\r\n");
                message.Append("\r\n");
                byte[] bytes = new UTF8Encoding(false).GetBytes(message.ToString());
                stream.Write(bytes, 0, bytes.Length);
                var reply = new byte[4];
                int read = 0;
                while (read < reply.Length)
                {
                    int n = stream.Read(reply, read, reply.Length - read);
                    if (n <= 0) break;
                    read += n;
                }
                return read >= 2 && reply[0] == (byte)'O' && reply[1] == (byte)'K';
            }
        }
        catch (Exception) { return false; }
    }

    private static int Show(string message)
    {
        MessageBox.Show(message, "iMindMap Mod", MessageBoxButtons.OK, MessageBoxIcon.Information);
        return 1;
    }

    // Windows command-line quoting, including trailing backslashes and embedded quotes.
    internal static string Quote(string value)
    {
        var result = new StringBuilder("\"");
        int slashes = 0;
        foreach (char c in value)
        {
            if (c == '\\') { slashes++; continue; }
            if (c == '"') result.Append('\\', slashes * 2 + 1).Append(c);
            else result.Append('\\', slashes).Append(c);
            slashes = 0;
        }
        result.Append('\\', slashes * 2).Append('"');
        return result.ToString();
    }
}
