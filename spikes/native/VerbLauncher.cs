using System;
using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.IO.Pipes;
using System.Text;

internal static class VerbLauncher
{
    private const string PipeName = "radial-spike-verb";

    private static int Main(string[] args)
    {
        long startTicks = DateTime.UtcNow.Ticks;
        long processStartTicks = startTicks;
        try
        {
            processStartTicks = Process.GetCurrentProcess().StartTime.ToUniversalTime().Ticks;
        }
        catch
        {
            // keep Main-entry time
        }

        try
        {
            using (var pipe = new NamedPipeClientStream(".", PipeName, PipeDirection.Out, PipeOptions.None))
            {
                pipe.Connect(2500);
                using (var writer = new StreamWriter(pipe, new UTF8Encoding(false)))
                {
                    writer.WriteLine(processStartTicks.ToString(CultureInfo.InvariantCulture));
                    writer.WriteLine(startTicks.ToString(CultureInfo.InvariantCulture));
                    writer.WriteLine(args.Length.ToString(CultureInfo.InvariantCulture));
                    foreach (string arg in args)
                    {
                        writer.WriteLine(arg);
                    }
                    writer.Flush();
                }
            }
            return 0;
        }
        catch (Exception e)
        {
            try
            {
                string log = Path.Combine(Path.GetTempPath(), "radial-spike-verb-fallback.log");
                File.AppendAllText(log, DateTime.UtcNow.ToString("o") + " " + e.GetType().Name + ": " + e.Message + Environment.NewLine);
            }
            catch
            {
            }
            return 2;
        }
    }
}
