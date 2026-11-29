// Portable adaptation of archived M3.86a.3 wallet provisioning harness.

package zknox.kcsim;

import javax.smartcardio.*;
import java.io.*;
import java.nio.file.*;
import java.security.Security;
import java.util.*;
import org.bouncycastle.jce.provider.BouncyCastleProvider;

import im.status.keycard.applet.KeycardCommandSet;
import im.status.keycard.applet.SecureChannelV2;
import im.status.keycard.desktop.PCSCCardChannel;
import im.status.keycard.io.APDUCommand;
import im.status.keycard.io.APDUResponse;

public class PhysicalStreamingProvision {

    static final HexFormat HEX=HexFormat.of();
    static final byte[] EMPTY=new byte[0];

    static void require(boolean ok,String label) {
        if (!ok)
            throw new IllegalStateException(label);
    }

    static void expect(
        String label,
        APDUResponse response,
        int expected
    ) {
        System.out.printf(
            "%s_SW: %04X%n",
            label,response.getSw()
        );

        require(response.getSw()==expected,label);
    }

    interface SecuredCommand {
        APDUResponse send(int ins) throws Exception;
    }

    static void open(KeycardCommandSet cmd)
        throws Exception {

        require(
            cmd.getSecureChannel()
                instanceof SecureChannelV2,
            "SCV2_REQUIRED"
        );

        cmd.autoOpenSecureChannel();

        System.out.println(
            "AUTHENTICATED_SCV2: PASS"
        );
    }

    static void run(String[] args) throws Exception {

        require(args.length==5 && args[4].equals("AUTHORIZE_KEYGEN"),"HARDWARE_AUTHORIZATION_REQUIRED");
        Security.addProvider(new BouncyCastleProvider());
        Path destination=Paths.get(args[0]);

        byte[] ca=Files.readAllBytes(
            Paths.get(args[1])
        );

        byte[] certificate=Files.readAllBytes(
            Paths.get(args[2])
        );

        var terminals=TerminalFactory.getDefault()
            .terminals().list();

        var matched=terminals.stream().filter(t -> t.getName().equals(args[3])).toList();
        require(matched.size()==1,"READER_SELECTION");
        var terminal=matched.get(0);

        Card card=terminal.connect("*");

        try {
            card.beginExclusive();

            require(
                card.getProtocol().equals("T=1"),
                "T1_REQUIRED"
            );

            var raw=card.getBasicChannel();

            var selected=raw.transmit(
                new CommandAPDU(
                    0,0xA4,4,0,
                    HEX.parseHex("F0424E3338324202"),
                    256
                )
            );

            require(
                selected.getSW()==0x9000 &&
                Arrays.equals(
                    selected.getData(),certificate
                ),
                "CARD_IDENTITY"
            );

            var channel=ResearchAids.wrap(
                new PCSCCardChannel(raw)
            );

            var cmd=new KeycardCommandSet(channel,ca);

            SecuredCommand secured=ins -> {

                APDUCommand apdu=
                    cmd.getSecureChannel()
                    .protectedCommand(
                        0x80,ins,0,0,EMPTY
                    );

                return cmd.getSecureChannel()
                    .transmit(channel,apdu);
            };

            expect(
                "INITIAL_SELECT",
                cmd.select(),0x9000
            );

            require(
                !cmd.getApplicationInfo()
                    .isInitializedCard(),
                "SIGNER_ALREADY_INITIALIZED"
            );

            require(
                cmd.getSecureChannel()
                    instanceof SecureChannelV2,
                "SCV2_REQUIRED"
            );

            System.out.println(
                "UNINITIALIZED_SIGNER: PASS"
            );

            java.io.Console console=System.console();
            require(console!=null,"INTERACTIVE_CONSOLE_REQUIRED");
            char[] mainChars=console.readPassword("New main PIN: ");
            char[] altChars=console.readPassword("New alternate PIN: ");
            char[] pukChars=console.readPassword("New PUK: ");
            require(mainChars!=null && altChars!=null && pukChars!=null,"CREDENTIAL_INPUT");
            String main=new String(mainChars), alt=new String(altChars), puk=new String(pukChars);
            Arrays.fill(mainChars,'\0'); Arrays.fill(altChars,'\0'); Arrays.fill(pukChars,'\0');
            require(main.matches("[0-9]{6}") && alt.matches("[0-9]{6}") &&
                puk.matches("[0-9]{12}") && !main.equals(alt),"CREDENTIAL_FORMAT");

            System.out.println(
                "INITIALIZATION_ATTEMPT: 1"
            );

            expect(
                "SIGNER_INITIALIZATION",
                cmd.init(
                    main,alt,puk,EMPTY,
                    (byte)3,(byte)5
                ),
                0x9000
            );

            expect(
                "POST_INIT_SELECT",
                cmd.select(),0x9000
            );

            require(
                cmd.getApplicationInfo()
                    .isInitializedCard(),
                "INITIALIZED_STATE"
            );

            open(cmd);

            expect(
                "PRE_PIN_PUBLIC_KEY_REJECTED",
                secured.send(0xB1),0x6985
            );

            expect(
                "MAIN_PIN_VERIFICATION",
                cmd.verifyPIN(main),0x9000
            );

            expect(
                "EMPTY_SPENDING_KEY_REJECTED",
                secured.send(0xB1),0x6985
            );

            System.out.println(
                "SPENDING_KEY_GENERATION_ATTEMPT: 1"
            );

            long started=System.nanoTime();

            APDUResponse generated=
                secured.send(0xBC);

            System.out.printf(
                Locale.ROOT,
                "KEY_GENERATION_MS: %.2f%n",
                (System.nanoTime()-started)/1e6
            );

            expect(
                "INTERNAL_SPENDING_KEY_GENERATION",
                generated,0x9000
            );

            byte[] publicKey=generated.getData();

            require(
                publicKey.length==65 &&
                publicKey[0]==4,
                "PUBLIC_KEY_ENCODING"
            );

            Files.write(
                destination.resolve(
                    "railgun-public-key.bin"
                ),
                publicKey
            );

            APDUResponse readback=
                secured.send(0xB1);

            expect(
                "PUBLIC_KEY_READBACK",
                readback,0x9000
            );

            require(
                Arrays.equals(
                    publicKey,readback.getData()
                ),
                "PUBLIC_KEY_MISMATCH"
            );

            System.out.println(
                "PUBLIC_KEY_STABILITY: PASS"
            );

            expect(
                "PERSISTENCE_RESELECT",
                cmd.select(),0x9000
            );

            open(cmd);

            expect(
                "RESELECT_PRE_PIN_REJECTED",
                secured.send(0xB1),0x6985
            );

            expect(
                "RESELECT_MAIN_PIN",
                cmd.verifyPIN(main),0x9000
            );

            APDUResponse persistent=
                secured.send(0xB1);

            expect(
                "PERSISTENT_PUBLIC_KEY",
                persistent,0x9000
            );

            require(
                Arrays.equals(
                    publicKey,persistent.getData()
                ),
                "PERSISTENT_PUBLIC_KEY_MISMATCH"
            );

            System.out.println(
                "KEY_PERSISTS_ACROSS_RESELECT: PASS"
            );

            main=null;
            alt=null;
            puk=null;

            System.out.println(
                "PHYSICAL_KEY_GENERATION: PASS"
            );

        } finally {
            try {
                card.endExclusive();
            } finally {
                card.disconnect(false);
            }
        }
    }

    public static void main(String[] args) {
        try {
            run(args);
        } catch (Exception e) {

            System.out.println(
                "EXCEPTION_CLASS: "+
                e.getClass().getName()
            );

            if (e instanceof IllegalStateException &&
                e.getMessage()!=null &&
                e.getMessage().matches("[A-Z0-9_]+")) {

                System.out.println(
                    "BLOCKED: "+e.getMessage()
                );
            }

            for (StackTraceElement frame:
                e.getStackTrace()) {

                if (frame.getClassName().startsWith(
                    "zknox.kcsim.PhysicalStreamingProvision"
                )) {

                    System.out.println(
                        "HARNESS_FAILURE_LINE: "+
                        frame.getLineNumber()
                    );

                    break;
                }
            }

            System.exit(1);
        }
    }
}
