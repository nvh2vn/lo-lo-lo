package probe;

import javacard.framework.*;
import javacard.security.*;
import javacardx.crypto.*;

/**
 * Applet thm dò (P0): kim tra simulator JCIDE h tr thut toán nào.
 * Lnh: 80 01 00 00 00  -> tr v dãy byte, mi thut toán 1 byte: 00 = chy c, khác 00 = li (mã reason, FF = li khác).
 * Th t: [0]AES_KEY [1]AES_CBC [2]AES_ECB [3]RSA2048_GEN [4]RSA1024_GEN [5]SHA256 [6]SECURE_RANDOM [7]RSA2048_SIGN_SHA256 [8]RSA_ISO9796_SIGN (SHA-256 không có trong API 2.2.2)
 */
public class probe extends Applet {
    public static void install(byte[] b, short o, byte l) { new probe().register(b, (short) (o + 1), b[o]); }

    public void process(APDU apdu) {
        if (selectingApplet()) return;
        byte[] buf = apdu.getBuffer();
        if (buf[ISO7816.OFFSET_INS] != (byte) 0x01) ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
        short n = 0;
        buf[n++] = testAesKey();
        buf[n++] = testAes(Cipher.ALG_AES_BLOCK_128_CBC_NOPAD);
        buf[n++] = testAes(Cipher.ALG_AES_BLOCK_128_ECB_NOPAD);
        buf[n++] = testRsaGen(KeyBuilder.LENGTH_RSA_2048);
        buf[n++] = testRsaGen(KeyBuilder.LENGTH_RSA_1024);
        buf[n++] = testSha256();
        buf[n++] = testRandom(RandomData.ALG_SECURE_RANDOM);
        buf[n++] = testRsaSign(Signature.ALG_RSA_SHA_PKCS1);
        buf[n++] = testRsaSign(Signature.ALG_RSA_SHA_ISO9796);
        apdu.setOutgoing();
        apdu.setOutgoingLength(n);
        apdu.sendBytes((short) 0, n);
    }

    private byte code(Throwable t) {
        if (t instanceof CryptoException) return (byte) ((CryptoException) t).getReason();
        return (byte) 0xFF;
    }

    private byte testAesKey() {
        try {
            AESKey k = (AESKey) KeyBuilder.buildKey(KeyBuilder.TYPE_AES, KeyBuilder.LENGTH_AES_128, false);
            k.setKey(new byte[16], (short) 0);
            return 0;
        } catch (Exception e) { return code(e); }
    }

    private byte testAes(byte alg) {
        try {
            AESKey k = (AESKey) KeyBuilder.buildKey(KeyBuilder.TYPE_AES, KeyBuilder.LENGTH_AES_128, false);
            k.setKey(new byte[16], (short) 0);
            Cipher c = Cipher.getInstance(alg, false);
            byte[] in = new byte[16], out = new byte[16], iv = new byte[16];
            if (alg == Cipher.ALG_AES_BLOCK_128_CBC_NOPAD) c.init(k, Cipher.MODE_ENCRYPT, iv, (short) 0, (short) 16);
            else c.init(k, Cipher.MODE_ENCRYPT);
            c.doFinal(in, (short) 0, (short) 16, out, (short) 0);
            return 0;
        } catch (Exception e) { return code(e); }
    }

    private byte testRsaGen(short bits) {
        try {
            KeyPair kp = new KeyPair(KeyPair.ALG_RSA, bits);
            kp.genKeyPair();
            return 0;
        } catch (Exception e) { return code(e); }
    }

    private byte testSha256() {
        try {
            MessageDigest md = MessageDigest.getInstance(MessageDigest.ALG_SHA_256, false);
            byte[] out = new byte[32];
            md.doFinal(new byte[4], (short) 0, (short) 4, out, (short) 0);
            return 0;
        } catch (Exception e) { return code(e); }
    }

    private byte testRandom(byte alg) {
        try {
            RandomData r = RandomData.getInstance(alg);
            r.generateData(new byte[8], (short) 0, (short) 8);
            return 0;
        } catch (Exception e) { return code(e); }
    }

    private byte testRsaSign(byte alg) {
        try {
            KeyPair kp = new KeyPair(KeyPair.ALG_RSA, KeyBuilder.LENGTH_RSA_1024);
            kp.genKeyPair();
            Signature s = Signature.getInstance(alg, false);
            s.init(kp.getPrivate(), Signature.MODE_SIGN);
            byte[] sig = new byte[128];
            s.sign(new byte[4], (short) 0, (short) 4, sig, (short) 0);
            return 0;
        } catch (Exception e) { return code(e); }
    }
}
