package zknox.kcsim;
import javax.smartcardio.*;
import java.util.*;
public final class PhysicalPreflight {
    public static void main(String[] args) throws Exception {
        if (args.length != 2 || !args[1].equals("AUTHORIZE_PREFLIGHT"))
            throw new IllegalArgumentException("HARDWARE_AUTHORIZATION_REQUIRED");
        var matches = TerminalFactory.getDefault().terminals().list().stream()
            .filter(t -> t.getName().equals(args[0])).toList();
        if (matches.size() != 1) throw new IllegalStateException("READER_SELECTION");
        Card card = matches.get(0).connect("*");
        try {
            card.beginExclusive();
            System.out.println("PROTOCOL: " + card.getProtocol());
            String[] labels = {"SIGNER", "IDENT", "CASH", "NDEF"};
            String[] aids = {"F0424E3338324201", "F0424E3338324202",
                "F0424E3338324203", "F0424E3338324204"};
            for (int i=0; i<aids.length; i++) {
                var response = card.getBasicChannel().transmit(
                    new CommandAPDU(0,0xA4,4,0,HexFormat.of().parseHex(aids[i]),256));
                System.out.printf("%s_SELECT_SW: %04X%n",labels[i],response.getSW());
            }
        } finally {
            try { card.endExclusive(); } finally { card.disconnect(false); }
        }
    }
}
