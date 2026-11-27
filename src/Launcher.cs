using System;
using System.Diagnostics;
using System.IO;
using System.Management;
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
        using (var mutex = new Mutex(true, @"Local\iMindMap10ModLauncher", out created))
        {
            if (!created) return Show("iMindMap Mod e gia in esecuzione.");
            try
            {
                string baseDir = Path.GetDirectoryName(Assembly.GetExecutingAssembly().Location);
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
            catch (Exception error)
            {
                return Show("Impossibile avviare iMindMap Mod.\n\n" + error.Message);
            }
            finally { mutex.ReleaseMutex(); }
        }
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
