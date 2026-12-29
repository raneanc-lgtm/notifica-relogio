package com.slimcreative.relogio;

import android.app.Notification;
import android.app.Person;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** O Android chama isso a cada notificacao nova. Nada fica rodando em loop. */
public class NotifService extends NotificationListenerService {
    private String lastKey = "";
    private long lastTime;
    /** hora da ultima mensagem ja enviada por conversa: repostagem/resposta nao reenvia */
    private final Map<String, Long> sentUpTo = new HashMap<>();

    @Override
    public void onListenerConnected() {
        WatchLink.get(this).ensureConnected();
        MusicBridge.start(this);
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null || sbn.isOngoing()) return;
        Set<String> apps = Prefs.apps(this);
        if (!apps.contains(sbn.getPackageName())) return;

        Notification n = sbn.getNotification();
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return; // "Novas mensagens: 5"

        Bundle ex = n.extras;
        // barra de progresso ("Enviando arquivo...", backup) nao e mensagem
        if (ex.getInt(Notification.EXTRA_PROGRESS_MAX, 0) > 0 || ex.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)) return;
        String cat = n.category == null ? "" : n.category;
        if (cat.equals(Notification.CATEGORY_PROGRESS) || cat.equals(Notification.CATEGORY_SERVICE)
                || cat.equals(Notification.CATEGORY_STATUS) || cat.equals(Notification.CATEGORY_SYSTEM)
                || cat.equals(Notification.CATEGORY_TRANSPORT) || cat.equals(Notification.CATEGORY_ERROR)) return;
        String pkg = sbn.getPackageName();
        boolean whats = pkg.startsWith("com.whatsapp");
        if (whats && !cat.equals(Notification.CATEGORY_MESSAGE)) return; // so mensagens do WhatsApp
        String title = str(ex.getCharSequence(Notification.EXTRA_TITLE));
        String text = str(ex.getCharSequence(Notification.EXTRA_TEXT));
        if (text.isEmpty()) text = str(ex.getCharSequence(Notification.EXTRA_BIG_TEXT));

        // Conversas (WhatsApp etc.): pega quem mandou e o texto da ultima mensagem
        Parcelable[] msgs = ex.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (msgs != null && msgs.length > 0 && msgs[msgs.length - 1] instanceof Bundle) {
            Bundle last = (Bundle) msgs[msgs.length - 1];
            String sender = senderOf(last);
            // ultima mensagem e minha (resposta, arquivo que enviei)? nao avisa
            String self = str(ex.getCharSequence("android.selfDisplayName")).toLowerCase(Locale.ROOT);
            String sl = sender.toLowerCase(Locale.ROOT);
            if (sl.equals("você") || sl.equals("voce") || sl.equals("you") || (!self.isEmpty() && sl.equals(self))) return;
            if (sender.isEmpty()) {
                for (int i = 0; i < msgs.length - 1; i++)
                    if (msgs[i] instanceof Bundle && !senderOf((Bundle) msgs[i]).isEmpty()) return; // so eu falei por ultimo
            }
            // mesma mensagem reapresentada (lida, respondida, atualizada): ja foi enviada
            long when = last.getLong("time", 0);
            if (when > 0) {
                Long done = sentUpTo.get(sbn.getKey());
                if (done != null && when <= done) return;
                sentUpTo.put(sbn.getKey(), when);
                if (sentUpTo.size() > 200) sentUpTo.clear();
            }
            String msgText = str(last.getCharSequence("text"));
            String convo = str(ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE));
            if (!msgText.isEmpty()) text = msgText;
            if (!sender.isEmpty()) {
                title = (!convo.isEmpty() && !convo.equals(sender)) ? sender + " (" + convo + ")" : sender;
            } else if (!convo.isEmpty()) {
                title = convo;
            }
        }
        // "Fulano (3 mensagens)" -> "Fulano"
        title = title.replaceAll("\\s*\\(\\d+ (mensagens|messages)\\)$", "");
        if (title.isEmpty() && text.isEmpty()) return;

        // evita vibrar 2x pela mesma mensagem
        String key = sbn.getPackageName() + "|" + title + "|" + text;
        long now = System.currentTimeMillis();
        if (key.equals(lastKey) && now - lastTime < 5000) return;
        lastKey = key;
        lastTime = now;

        // o relogio guarda ate 120 bytes por aviso: texto maior vai em partes, na ordem
        WatchLink.get(this).sendNotificationParts(Packet.APP_WHATSAPP, title, splitText(text, 112, 4));
    }

    private static String senderOf(Bundle b) {
        String s = str(b.getCharSequence("sender"));
        if (s.isEmpty() && Build.VERSION.SDK_INT >= 28) s = personName(b.get("sender_person"));
        return s;
    }

    /** Corta em pedacos de ate maxBytes (UTF-8), de preferencia em espaco; ate maxParts pedacos. */
    static List<String> splitText(String text, int maxBytes, int maxParts) {
        List<String> out = new ArrayList<>();
        String rest = text.replace('\n', ' ').trim();
        if (rest.isEmpty()) rest = " ";
        while (!rest.isEmpty()) {
            if (rest.getBytes(StandardCharsets.UTF_8).length <= maxBytes + 4 || out.size() == maxParts - 1) {
                out.add(rest);
                break;
            }
            int bytes = 0, end = 0, lastSpace = -1;
            while (end < rest.length()) {
                int cp = rest.codePointAt(end);
                int n = new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8).length;
                if (bytes + n > maxBytes) break;
                bytes += n;
                if (cp == ' ') lastSpace = end;
                end += Character.charCount(cp);
            }
            if (lastSpace > end / 2) end = lastSpace;
            out.add(rest.substring(0, end).trim());
            rest = rest.substring(end).trim();
        }
        List<String> res = new ArrayList<>();
        for (int i = 0; i < out.size(); i++)
            res.add((i > 0 ? "…" : "") + out.get(i) + (i < out.size() - 1 ? "…" : ""));
        return res;
    }

    private static String personName(Object o) {
        return (o instanceof Person) ? str(((Person) o).getName()) : "";
    }

    private static String str(CharSequence cs) { return cs == null ? "" : cs.toString().trim(); }
}
