package app.carhome.launcher;

import java.util.Locale;
import java.util.regex.Pattern;

/** Local command routing. Unknown or incomplete commands are never executed. */
final class SarthiCommand {
    enum Kind { NAV, HOME, WORK, PLAY, PAUSE, NEXT, PREVIOUS, UP, DOWN, MUTE, OPEN, CALL, GOODBYE, UNKNOWN }
    final Kind kind;
    final String value;
    private SarthiCommand(Kind kind, String value) { this.kind = kind; this.value = value; }
    private static SarthiCommand of(Kind k) { return new SarthiCommand(k, ""); }
    private static boolean has(String s, String re) { return Pattern.compile(re, Pattern.UNICODE_CASE).matcher(s).find(); }

    static SarthiCommand parse(String input) {
        if (input == null) return of(Kind.UNKNOWN);
        String s = input.toLowerCase(Locale.ROOT).replaceAll("[\\p{Punct}।]+", " ").trim().replaceAll("\\s+", " ");
        if (s.isEmpty()) return of(Kind.UNKNOWN);
        if (has(s, "^(goodbye|bye|bye sarthi|alvida|पुन्हा भेटू)$")) return of(Kind.GOODBYE);
        if (has(s, "mute|म्यूट|म्युट|आवाज बंद|awaaz band|awaz band")) return of(Kind.MUTE);
        if (has(s, "volume|awaaz|awaz|आवाज|आवाज़|व्हॉल्यूम|sound")) {
            if (has(s, "कम|कमी|down|lower|kami|kam ")) return of(Kind.DOWN);
            if (has(s, "वाढ|बढ़|बढ|up|louder|wadh|badh|vadha")) return of(Kind.UP);
        }
        if (has(s, "next|अगला गाना|पुढच|pudhcha|agla song")) return of(Kind.NEXT);
        if (has(s, "previous|पिछला गाना|मागच|magcha|pichla")) return of(Kind.PREVIOUS);
        if (has(s, "^stop$|stop music|pause|music stop|गाना बंद|गाणं बंद|गाणे बंद|music band|gaana band|गाणं थांब")) return of(Kind.PAUSE);
        if (has(s, "^(call|phone|dial|फोन|कॉल|phone kara) ")) {
            String v = s.replaceFirst("^(call|phone|dial|फोन|कॉल)\\s+", "").replaceAll("\\s+(la|ko|kar|karo|करा|कर)$", "").trim();
            return v.isEmpty() ? of(Kind.UNKNOWN) : new SarthiCommand(Kind.CALL, v);
        }
        if (has(s, "^(open|launch|उघड|खोलो|खोल) ")) {
            String v = s.replaceFirst("^(open|launch|उघड|खोलो|खोल)\\s+", "").trim();
            return v.isEmpty() ? of(Kind.UNKNOWN) : new SarthiCommand(Kind.OPEN, v);
        }
        if (has(s, "map|navigate|navigation|directions|take me|gheun chal|la chal|gheऊन|घेऊन चल|नकाशा|नॅव्हिगेशन|नॅविगेशन|मैप|नकाश|चलो|jane ka|jaana hai|ला चल|जायचं")) {
            if (has(s, "home|ghari|घर|घरी|ghar")) return of(Kind.HOME);
            if (has(s, "office|work|ऑफिस|ऑफ़िस|कामावर")) return of(Kind.WORK);
            String v = s.replaceAll("^(take me to|navigate to|directions to|map to|go to|map|navigate)\\s+", "")
                    .replaceAll("\\s+(cha|chya|ka|la|ko|जाने का|ला|चा|चे|चा)\\s*(map|मैप|नकाशा)?\\s*(lagao|laga|lavto|lav|लावा|लाव|लगाओ|gheun chal|घेऊन चल|chal)?$", "")
                    .replaceAll("\\s+(map|मैप|नकाशा)(\\s+(lagao|lavto|lav|लावा|लाव|लगाओ))?$", "")
                    .replaceAll("\\s+(jane ka|jane|jaana hai|gheun chal|la chal|घेऊन चल|चलो|ला चल)$", "").trim();
            return v.isEmpty() || has(v, "^(map|मैप|नकाशा)$") ? of(Kind.UNKNOWN) : new SarthiCommand(Kind.NAV, v);
        }
        if (has(s, "play|music|song|gaana|gana|gane|गाण|गाना|संगीत|वाजव")) {
            String v = s.replaceAll("^(play|music play|song|गाणे|गाणं|गाना|संगीत)\\s*", "")
                    .replaceAll("\\s*(karo|kara|lagao|lavto|लावा|करा|कर|वाजव)$", "")
                    .replaceAll("^(yeh wala gaana|music|gaana|gana|gane)\\s*", "").trim();
            return new SarthiCommand(Kind.PLAY, v);
        }
        return of(Kind.UNKNOWN);
    }
}
