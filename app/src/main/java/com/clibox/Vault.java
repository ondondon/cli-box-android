package com.clibox;

import android.content.*;
import android.security.keystore.*;
import java.security.*;
import java.util.Base64;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import static com.clibox.Archives.check;

/** Only user-provided developer keys. Codex owns its own sign-in. */
final class Vault {
    final SharedPreferences prefs;
    Vault(Context c) { prefs=c.getSharedPreferences("credentials",Context.MODE_PRIVATE); }
    boolean has(Depot.Tool t) { return prefs.contains(t.id); }
    KeyStore store() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore"); ks.load(null); return ks;
    }
    void forget(Depot.Tool t) throws Exception {
        store().deleteEntry("api_"+t.id);
        check(prefs.edit().remove(t.id).commit(),"未能清除本機密鑰");
    }
    void save(Depot.Tool t,String key) throws Exception {
        check(t!=Depot.Tool.CODEX && key.matches("[!-~]{12,500}"),"請檢查 API Key 格式");
        String alias="api_"+t.id;
        KeyGenerator gen=KeyGenerator.getInstance("AES","AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        Cipher aes=Cipher.getInstance("AES/GCM/NoPadding");
        aes.init(Cipher.ENCRYPT_MODE,gen.generateKey());
        String encrypted=Base64.getEncoder().encodeToString(aes.getIV())+"."+
            Base64.getEncoder().encodeToString(aes.doFinal(key.getBytes("UTF-8")));
        check(prefs.edit().putString(t.id,encrypted).commit(),"未能儲存 API Key");
    }
    String get(Depot.Tool t) throws Exception {
        String[] parts=prefs.getString(t.id,"").split("\\.");
        check(parts.length==2,"請先設定個人 API Key");
        Cipher aes=Cipher.getInstance("AES/GCM/NoPadding");
        aes.init(Cipher.DECRYPT_MODE,store().getKey("api_"+t.id,null),
            new GCMParameterSpec(128,Base64.getDecoder().decode(parts[0])));
        return new String(aes.doFinal(Base64.getDecoder().decode(parts[1])),"UTF-8");
    }
}
