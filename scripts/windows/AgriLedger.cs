using System;
using System.Diagnostics;
using System.IO;
using System.Reflection;
using System.Text;

[assembly: AssemblyTitle("AgriLedger")]
[assembly: AssemblyProduct("AgriLedger")]

internal static class AgriLedger
{
    private static int Main(string[] args)
    {
        if (args.Length > 1 || (args.Length == 1 && args[0] != "--check"))
        {
            Console.Error.WriteLine("Supported option: --check");
            return 2;
        }

        using (var resource = Assembly.GetExecutingAssembly().GetManifestResourceStream("desktop.ps1"))
        using (var reader = new StreamReader(resource))
        {
            var command = Convert.ToBase64String(Encoding.Unicode.GetBytes(reader.ReadToEnd()));
            var powershell = Path.Combine(Environment.SystemDirectory, @"WindowsPowerShell\v1.0\powershell.exe");
            var start = new ProcessStartInfo(powershell,
                "-NoProfile -NonInteractive -STA -ExecutionPolicy Bypass -OutputFormat Text -EncodedCommand " + command);
            start.UseShellExecute = false;
            start.EnvironmentVariables["AGRILEDGER_EXE"] = Assembly.GetExecutingAssembly().Location;
            start.EnvironmentVariables["AGRILEDGER_CHECK"] = args.Length == 1 ? "1" : "0";
#if SETUP
            start.EnvironmentVariables["AGRILEDGER_MODE"] = "setup";
#else
            start.EnvironmentVariables["AGRILEDGER_MODE"] = "run";
#endif
            using (var process = Process.Start(start))
            {
                process.WaitForExit();
                return process.ExitCode;
            }
        }
    }
}
