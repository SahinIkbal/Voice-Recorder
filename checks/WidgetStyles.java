import org.fossify.voicerecorder.helpers.WidgetStyle;
import org.json.JSONObject;

// Run with the compiled release classes, Kotlin stdlib, and the Android JSON compatibility jar.
class WidgetStyles {
    static void roundTrip(WidgetStyle style) {
        if (!style.equals(WidgetStyle.Companion.decode(style.encode()))) {
            throw new AssertionError("Widget style failed to round trip");
        }
    }

    public static void main(String[] args) throws Exception {
        WidgetStyle defaults = new WidgetStyle();
        roundTrip(defaults);
        for (int h = 0; h < 3; ++h) {
            for (int r = 0; r < 4; ++r) {
                roundTrip(new WidgetStyle("Take", "Done", "Wait", "Go", "★", 0xff203040,
                    0xff4eafa1, 0xffdd7766, r, h, 75, 11, false, true, false));
            }
        }
        if (!defaults.equals(WidgetStyle.Companion.decode("{invalid"))) throw new AssertionError("Fallback");
        String bad = new JSONObject(defaults.encode()).put("height", -7).put("radius", 45)
            .put("font", 300).put("opacity", -999).toString();
        WidgetStyle safe = WidgetStyle.Companion.decode(bad);
        if (safe.getHeight()!=0 || safe.getRadius()!=3 || safe.getFont()!=17 || safe.getOpacity()!=25) {
            throw new AssertionError("Out-of-range style values");
        }
        System.out.println("13 style round trips, fallback and bounds passed");
    }
}
