# CCLicenses example for Java and Minecraft plugins

A Java 17 program that only runs with a valid CCLicenses license. The same `.jar` is also a plugin for
Paper servers, so you can see both cases.

Requires Java 17 or newer. Signatures use the Ed25519 support included in Java; the only dependency is Gson.

## Set it up

1. In the CCLicenses console, create an application and generate a license key to test with.
2. Open **Applications > Integration** and copy the values into [`src/main/java/example/LicenseConfig.java`](src/main/java/example/LicenseConfig.java): API address, application name, Owner ID and public key.
3. Run it and enter the test key:

```sh
./gradlew jar
java -jar build/libs/licensed-app-1.0.0.jar
```

These values are not secret, but they must be **inside** the program. In a file that the customer
can edit, they could be replaced to point the program to a fake server.

> **Never put the seller key in this program.** It can create and delete licenses. It belongs only on your own server.

## What it does

- Signs every request with a key created for that session, and checks the signature of every answer with the public key of your application. A fake server cannot approve a license.
- Links the license to the computer with CC-HWID, explained below.
- Checks the license again every minute. A ban, a pause or the end of the license stops the program while it is running.
- Keeps working through short connection problems, but does not start without checking the license.
- Sends the hash of the program, so you can reject modified copies.

## CC-HWID: the hardware ID

A single identifier, such as the Windows machine GUID, changes when the system is reinstalled and is easy to edit.
[`src/main/java/example/Hardware.java`](src/main/java/example/Hardware.java) reads several independent parts instead: system board, motherboard, disks, memory, processor,
graphics card, network card and operating system.

- Each part is hashed together with the name of your application. Serial numbers never leave the computer.
- The server compares the parts. While at least 60% of their weight matches, it is the same computer: a new disk, more memory or a reinstalled system do not need a reset. Each accepted change is remembered and shown in the history of the license.
- Nothing is stored on the computer, so there is nothing to delete to look like a new one.
- It does not need administrator rights.

If you replace almost everything at once, reset the device from the console.

## In a Minecraft plugin

[`LicensedPlugin.java`](src/main/java/example/LicensedPlugin.java) checks the license in `onEnable` and disables
the plugin if it is not valid. The buyer writes the key in `config.yml`. Change the package, `plugin.yml` and the
class name to your own.

Inside a container (Docker, Pterodactyl and similar) few hardware parts can be read, and the container can look like
another computer when it is created again. Share the identifier of the host with
`-v /etc/machine-id:/etc/machine-id:ro`, or turn off **Lock license to HWID** and use the IP lock.

## Program hash

1. Build the final file, the one you give to customers. If you protect or sign it, do that first.
2. Get its hash:

```sh
java -jar build/libs/licensed-app-1.0.0.jar --hash
```

3. Paste it in **App settings > Program hash** and turn the check on. You can also choose the file there.

The hash covers the whole `.jar`. Keep the hash of the previous version in the list until your customers have updated.
A modified program can lie about its own hash, so use this together with code protection.

## Certificate pinning (optional)

The answers are already signed, so a fake certificate is not enough to approve a license. Pinning adds
a second barrier: nobody can read the traffic by installing their own certificate. To get the value of a server:

```sh
openssl s_client -connect YOUR-LICENSES-HOST:443 -servername YOUR-LICENSES-HOST </dev/null \
  | openssl x509 -pubkey -noout | openssl pkey -pubin -outform der \
  | openssl dgst -sha256 -binary | base64
```

Add it to `TLS_PINS` together with a **backup pin**. Certificates are renewed often and their key can
change: with a single pin, every copy of your program would stop working that day.

## Files

| File | What it is |
|---|---|
| [`src/main/java/example/LicenseConfig.java`](src/main/java/example/LicenseConfig.java) | The values of your application |
| [`src/main/java/example/CCLicensesClient.java`](src/main/java/example/CCLicensesClient.java) | Client for the CCLicenses API |
| [`src/main/java/example/LicenseGuard.java`](src/main/java/example/LicenseGuard.java) | Signs in and checks again every minute |
| [`src/main/java/example/PinnedTrustManager.java`](src/main/java/example/PinnedTrustManager.java) | Certificate pinning |
| [`src/main/java/example/Hardware.java`](src/main/java/example/Hardware.java) | CC-HWID hardware ID |
| [`src/main/java/example/ProgramFile.java`](src/main/java/example/ProgramFile.java) | Program hash |
| [`src/main/java/example/Main.java`](src/main/java/example/Main.java) | Console program |
| [`src/main/java/example/LicensedPlugin.java`](src/main/java/example/LicensedPlugin.java) | Paper plugin |

## Other examples

[C#](https://github.com/CCObfuscator/CCLicenses-CSharp-Example) · [WPF](https://github.com/CCObfuscator/CCLicenses-WPF-Example) · [VB.NET](https://github.com/CCObfuscator/CCLicenses-VBNet-Example) · [C++](https://github.com/CCObfuscator/CCLicenses-Cpp-Example) · [Rust](https://github.com/CCObfuscator/CCLicenses-Rust-Example) · [Go](https://github.com/CCObfuscator/CCLicenses-Go-Example) · [Python](https://github.com/CCObfuscator/CCLicenses-Python-Example) · [JavaScript (Node.js)](https://github.com/CCObfuscator/CCLicenses-JavaScript-Example) · [TypeScript](https://github.com/CCObfuscator/CCLicenses-TypeScript-Example) · [React (Electron)](https://github.com/CCObfuscator/CCLicenses-React-Example) · [Vue (Electron)](https://github.com/CCObfuscator/CCLicenses-Vue-Example) · [Unity](https://github.com/CCObfuscator/CCLicenses-Unity-Example) · [PHP](https://github.com/CCObfuscator/CCLicenses-PHP-Example) · [Ruby](https://github.com/CCObfuscator/CCLicenses-Ruby-Example) · [Perl](https://github.com/CCObfuscator/CCLicenses-Perl-Example) · [Lua](https://github.com/CCObfuscator/CCLicenses-Lua-Example) · [Discord bot that needs a license](https://github.com/CCObfuscator/CCLicenses-DiscordBot-Example) · [Discord bot to sell and manage licenses](https://github.com/CCObfuscator/CCLicenses-SellerBot-Example)

## About

CCLicenses is part of **CCStudios**. To make your program harder to modify, protect it before you publish it with our own tool, [CCObfuscator](https://ccobfuscator.com/), which protects `.jar` files.

License: [MIT](LICENSE). You can use this code in your own commercial programs.
