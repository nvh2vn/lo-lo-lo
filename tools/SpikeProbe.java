import javax.smartcardio.*;
/** Spike P0: SELECT applet theo AID (hex, tham số 1) rồi gửi lệnh thăm dò 80 01 00 00 00. */
public class SpikeProbe {
    static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02X ", x)); return s.toString().trim(); }
    public static void main(String[] a) throws Exception {
        CardTerminal t = TerminalFactory.getDefault().terminals().list().get(0);
        Card c = t.connect("*");
        System.out.println("ATR: " + hex(c.getATR().getBytes()) + "  protocol=" + c.getProtocol());
        CardChannel ch = c.getBasicChannel();
        byte[] aid = new java.math.BigInteger(a[0].replace(" ", ""), 16).toByteArray();
        if (aid[0] == 0 && aid.length > 1) aid = java.util.Arrays.copyOfRange(aid, 1, aid.length);
        ResponseAPDU r = ch.transmit(new CommandAPDU(0x00, 0xA4, 0x04, 0x00, aid));
        System.out.printf("SELECT -> SW=%04X%n", r.getSW());
        r = ch.transmit(new CommandAPDU(0x80, 0x01, 0, 0, 16));
        System.out.printf("PROBE  -> SW=%04X data=%s%n", r.getSW(), hex(r.getData()));
        c.disconnect(false);
    }
}
