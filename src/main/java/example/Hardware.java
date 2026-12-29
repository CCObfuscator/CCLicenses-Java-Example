package example;

import java.io.IOException;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * CC-HWID: identifies this computer by several independent parts instead of a single value.
 *
 * <p>Each part is hashed together with the application name, so serial numbers never leave the
 * computer. The server recognises the computer while most of its parts are the same: a new disk, more
 * memory or a reinstalled system do not need a reset. Nothing is stored on the computer, so there is
 * nothing to delete to look like a new one. It does not need administrator rights.
 */
final class Hardware {
    /** code => how many values are kept. The codes and these limits are fixed by the server. */
    private static final Map<String, Integer> LIMITS = Map.of("sm", 1, "bb", 1, "dk", 3, "rm", 4, "cp", 1, "gp", 2, "mc", 3, "os", 1);

    /** Many boards leave texts such as "Default string": they would be equal on thousands of computers. */
    private static final Pattern PLACEHOLDERS = Pattern.compile("TOBEFILLED.*|DEFAULTSTRING|SYSTEMSERIALNUMBER|(BASE|MOTHER)?BOARDSERIAL.*|SERIALNUMBER|NONE"
            + "|NOTSPECIFIED|NOTAPPLICABLE|NOTAVAILABLE|NOTPROVIDED|UNKNOWN|INVALID|EMPTY|OEM|0?123456789.*|03000200040005000006000700080009");
    private static final Set<String> VIRTUAL_MAKERS = Set.of("005056", "000C29", "000569", "080027", "00155D", "001C42");

    private Hardware() {}

    static String id(String appName) throws Exception {
        Map<String, Set<String>> parts = new TreeMap<>();
        BiConsumer<String, String> add = (code, value) -> {
            String clean = value.strip().replaceAll("\\s+", " ").toUpperCase(java.util.Locale.ROOT);
            if (!LIMITS.containsKey(code) || !isReal(clean)) return;
            try {
                String hash = CCLicensesClient.sha256(("cchwid1\n" + appName + "\n" + code + "\n" + clean).getBytes(StandardCharsets.UTF_8));
                parts.computeIfAbsent(code, key -> new TreeSet<>()).add(hash.substring(0, 20));
            } catch (java.security.GeneralSecurityException impossible) {
                throw new IllegalStateException(impossible);
            }
        };
        String system = System.getProperty("os.name");
        if (system.startsWith("Windows")) readWindows(add);
        else if (system.startsWith("Mac")) readMac(add);
        else readLinux(add);
        readNetworkCards(add);

        StringBuilder id = new StringBuilder("cch1");
        parts.forEach((code, hashes) -> hashes.stream().limit(LIMITS.get(code)).forEach(hash -> id.append('.').append(code).append(hash)));
        return id.toString();
    }

    private static boolean isReal(String value) {
        String serial = value.substring(value.lastIndexOf('|') + 1).replaceAll("[^A-Z0-9]", "");
        return serial.length() >= 4 && serial.chars().distinct().count() > 1 && !PLACEHOLDERS.matcher(serial).matches();
    }

    /** Random addresses (second bit of the first byte) and virtual machine adapters change too often. */
    private static void readNetworkCards(BiConsumer<String, String> add) throws IOException {
        for (NetworkInterface card : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            byte[] address = card.getHardwareAddress();
            if (address == null || address.length != 6 || (address[0] & 3) != 0) continue;
            String text = HexFormat.of().withUpperCase().formatHex(address);
            if (!VIRTUAL_MAKERS.contains(text.substring(0, 6))) add.accept("mc", text);
        }
    }

    private static void readWindows(BiConsumer<String, String> add) throws Exception {
        // Java 17 cannot ask the firmware directly, so Windows answers through CIM. Full path: the first
        // "powershell.exe" found in PATH could belong to someone else.
        String script = """
                $ErrorActionPreference = 'SilentlyContinue'
                Get-CimInstance Win32_ComputerSystemProduct | % { 'sm=' + $_.UUID.Replace('-', '') }
                Get-CimInstance Win32_BaseBoard | % { 'bb=' + $_.Product + '|' + $_.SerialNumber }
                Get-CimInstance Win32_Processor | select -First 1 | % { 'cp=' + $_.ProcessorId + '|' + $_.Name }
                Get-CimInstance Win32_PhysicalMemory | % { 'rm=' + $_.PartNumber + '|' + $_.SerialNumber }
                Get-CimInstance Win32_DiskDrive | ? { $_.InterfaceType -ne 'USB' -and $_.PNPDeviceID -notlike 'USB*' } | % { 'dk=' + $_.SerialNumber }
                Get-CimInstance Win32_VideoController | ? PNPDeviceID -like 'PCI*' | % { 'gp=' + $_.PNPDeviceID.Split('\\')[1] }
                'os=' + (Get-ItemProperty HKLM:\\SOFTWARE\\Microsoft\\Cryptography).MachineGuid
                """;
        String root = System.getenv().getOrDefault("SystemRoot", "C:\\Windows");
        // Encoded so that no quote or line break is lost on the way.
        String encoded = java.util.Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
        for (String line : run(root + "\\System32\\WindowsPowerShell\\v1.0\\powershell.exe", "-NoProfile", "-NonInteractive", "-EncodedCommand", encoded).split("\\R")) {
            if (line.length() > 3 && line.charAt(2) == '=') add.accept(line.substring(0, 2), line.substring(3));
        }
    }

    private static void readLinux(BiConsumer<String, String> add) throws IOException {
        // These two can only be read by root; without them the other parts are enough.
        add.accept("sm", read("/sys/class/dmi/id/product_uuid").replace("-", ""));
        add.accept("bb", read("/sys/class/dmi/id/board_name") + "|" + read("/sys/class/dmi/id/board_serial"));
        for (Path disk : list("/dev/disk/by-id")) {
            String name = disk.getFileName().toString();
            if (name.matches("(nvme|ata|scsi|virtio)-(?!eui|nvme|.*-part[0-9]+$).*")) add.accept("dk", name);
        }
        add.accept("cp", find("(?m)^model name\\s*:\\s*(.+)$", read("/proc/cpuinfo")));
        for (Path device : list("/sys/bus/pci/devices")) {
            if (read(device + "/class").startsWith("0x03")) add.accept("gp", read(device + "/vendor") + read(device + "/device") + read(device + "/subsystem_device"));
        }
        // In a container, share the file of the host: docker run -v /etc/machine-id:/etc/machine-id:ro
        String machine = read("/etc/machine-id");
        add.accept("os", machine.isEmpty() ? InetAddress.getLocalHost().getHostName() : machine);
    }

    private static void readMac(BiConsumer<String, String> add) throws Exception {
        String board = run("/usr/sbin/ioreg", "-rd1", "-c", "IOPlatformExpertDevice");
        add.accept("sm", find("\"IOPlatformUUID\" = \"([^\"]+)\"", board));
        add.accept("bb", find("\"IOPlatformSerialNumber\" = \"([^\"]+)\"", board));
        add.accept("cp", run("/usr/sbin/sysctl", "-n", "machdep.cpu.brand_string"));
    }

    private static String run(String... command) throws Exception {
        Process process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        process.getOutputStream().close();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (!process.waitFor(30, TimeUnit.SECONDS)) process.destroyForcibly();
        return output;
    }

    private static String read(String file) {
        try {
            return Files.readString(Path.of(file)).strip();
        } catch (IOException notReadable) {
            return "";
        }
    }

    private static List<Path> list(String folder) {
        try (Stream<Path> files = Files.list(Path.of(folder))) {
            return files.sorted().toList();
        } catch (IOException notReadable) {
            return List.of();
        }
    }

    private static String find(String pattern, String text) {
        Matcher matcher = Pattern.compile(pattern).matcher(text);
        return matcher.find() ? matcher.group(1) : "";
    }
}
