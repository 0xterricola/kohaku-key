// Portable adaptation of archived M3.86a.3 identity harness.

package zknox.kcsim;

import javax.smartcardio.*;
import java.nio.file.*;
import java.security.KeyPair;
import java.security.Security;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.jce.interfaces.ECPublicKey;
import org.bouncycastle.jce.interfaces.ECPrivateKey;

import im.status.keycard.applet.Certificate;
import im.status.keycard.applet.IdentCommandSet;
import im.status.keycard.applet.KeycardCommandSet;
import im.status.keycard.applet.SecureChannelV2;
import im.status.keycard.desktop.PCSCCardChannel;
import im.status.keycard.io.APDUCommand;
import im.status.keycard.io.APDUResponse;

public final class PhysicalIdentity {

    static final HexFormat HEX = HexFormat.of();

    static void require(boolean ok, String label) {
        if (!ok) throw new IllegalStateException(label);
    }

    static ResponseAPDU select(
        javax.smartcardio.CardChannel channel,
        String aid
    ) throws Exception {
        return channel.transmit(
            new CommandAPDU(
                0, 0xA4, 4, 0,
                HEX.parseHex(aid), 256
            )
        );
    }

    static byte[] width32(byte[] value) {
        int offset = value.length == 33 &&
                     value[0] == 0 ? 1 : 0;

        int length = value.length - offset;

        require(length <= 32, "SCALAR_WIDTH");

        byte[] result = new byte[32];

        System.arraycopy(
            value, offset,
            result, 32-length, length
        );

        return result;
    }

    static void expect(
        String label, APDUResponse r, int sw
    ) {
        System.out.printf(
            "%s_SW: %04X%n", label, r.getSw()
        );

        require(r.getSw() == sw, label);
    }

    static void run(String[] args) throws Exception {

        require(args.length==3 && args[2].equals("AUTHORIZE_IDENTITY"),"HARDWARE_AUTHORIZATION_REQUIRED");
        Security.addProvider(new BouncyCastleProvider());
        Path work = Paths.get(args[0]);

        List<CardTerminal> terminals =
            TerminalFactory.getDefault()
                .terminals().list();

        List<CardTerminal> matched = terminals.stream().filter(t -> t.getName().equals(args[1])).toList();
        require(matched.size() == 1, "READER_SELECTION");
        CardTerminal terminal = matched.get(0);

        Card card = terminal.connect("*");

        byte[] payload = new byte[130];
        byte[] privateBytes = null;

        try {
            card.beginExclusive();

            javax.smartcardio.CardChannel raw =
                card.getBasicChannel();

            // Retired identity removed; exact registry verified externally.

            ResponseAPDU empty = select(
                raw, "F0424E3338324202"
            );

            require(empty.getSW() == 0x9000 &&
                empty.getData().length == 0,
                "NEW_IDENTITY_NOT_EMPTY");

            // Fresh disposable research CA and identity.
            KeyPair ca = Certificate.generateIdentKeyPair();
            KeyPair id = Certificate.generateIdentKeyPair();

            byte[] caPublic =
                ((ECPublicKey)ca.getPublic())
                    .getQ().getEncoded(true);

            Certificate cert =
                Certificate.createCertificate(ca, id);

            byte[] idPublic =
                ((ECPublicKey)id.getPublic())
                    .getQ().getEncoded(true);

            byte[] r = width32(cert.getR());
            byte[] s = width32(cert.getS());

            privateBytes = width32(
                ((ECPrivateKey)id.getPrivate())
                    .getD().toByteArray()
            );

            require(idPublic.length == 33,
                    "IDENTITY_PUBLIC_WIDTH");

            require(cert.getRecId() >= 0 &&
                    cert.getRecId() <= 3,
                    "RECOVERY_ID");

            System.arraycopy(idPublic, 0, payload, 0, 33);
            System.arraycopy(r, 0, payload, 33, 32);
            System.arraycopy(s, 0, payload, 65, 32);

            payload[97] = (byte)cert.getRecId();

            System.arraycopy(
                privateBytes, 0, payload, 98, 32
            );

            byte[] publicCert =
                Arrays.copyOf(payload, 98);

            require(Arrays.equals(
                Certificate.fromTLV(publicCert)
                    .getPublicKey(),
                caPublic
            ), "CERTIFICATE_CA_RECOVERY");

            System.out.println(
                "CERTIFICATE_CA_RECOVERY: PASS"
            );

            System.out.println(
                "IDENTITY_PAYLOAD_BYTES: 130"
            );

            // Persist public information before the write
            // so the trust anchor survives a transport failure.
            Files.write(
                work.resolve("research-ca-public.bin"),
                caPublic
            );

            Files.write(
                work.resolve("research-certificate.bin"),
                publicCert
            );

            im.status.keycard.io.CardChannel channel =
                ResearchAids.wrap(new PCSCCardChannel(raw));

            IdentCommandSet ident =
                new IdentCommandSet(channel);

            expect(
                "NEW_IDENT_SELECT",
                ident.select(),
                0x9000
            );

            // Exactly one identity provisioning attempt.
            System.out.println(
                "IDENTITY_STORE_ATTEMPT: 1"
            );

            APDUResponse stored;

            try {
                stored = ident.storeData(payload);
            } finally {
                Arrays.fill(payload, (byte)0);
                Arrays.fill(privateBytes, (byte)0);
            }

            expect("IDENTITY_STORE", stored, 0x9000);

            ResponseAPDU readback = select(
                raw, "F0424E3338324202"
            );

            require(readback.getSW() == 0x9000 &&
                Arrays.equals(
                    readback.getData(), publicCert
                ), "IDENTITY_READBACK");

            System.out.println(
                "IDENTITY_READBACK: PASS"
            );

            KeycardCommandSet cmd =
                new KeycardCommandSet(channel, caPublic);

            expect(
                "CORRECTED_KEYCARD_SELECT",
                cmd.select(),
                0x9000
            );

            require(
                cmd.getSecureChannel()
                    instanceof SecureChannelV2,
                "SCV2_REQUIRED"
            );

            cmd.autoOpenSecureChannel();

            System.out.println(
                "AUTHENTICATED_SCV2: PASS"
            );

            APDUCommand apdu =
                cmd.getSecureChannel().protectedCommand(
                    0x80, 0xB1, 0, 0, new byte[0]
                );

            expect(
                "PRE_INIT_PUBLIC_KEY_REJECTED",
                cmd.getSecureChannel().transmit(
                    channel, apdu
                ),
                0x6985
            );

        } finally {
            Arrays.fill(payload, (byte)0);

            if (privateBytes != null)
                Arrays.fill(privateBytes, (byte)0);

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
                "EXCEPTION_CLASS: " +
                e.getClass().getName()
            );

            if (e instanceof IllegalStateException)
                System.out.println(
                    "BLOCKED: " + e.getMessage()
                );

            System.exit(1);
        }
    }
}
