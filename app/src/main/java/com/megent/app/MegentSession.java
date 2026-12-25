package com.megent.app;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.service.voice.VoiceInteractionSession;

/** Runs when the assistant gesture is used (power button hold, home swipe, headset button). Opens Megent ready to listen. */
public class MegentSession extends VoiceInteractionSession {
    public MegentSession(Context context) { super(context); }

    @Override public void onShow(Bundle args, int showFlags) {
        super.onShow(args, showFlags);
        if (OverlayAssistant.canShow(getContext())) { OverlayAssistant.get(getContext()).show(""); hide(); return; }
        Intent i = new Intent(getContext(), MainActivity.class).putExtra("command", "")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try { startAssistantActivity(i); }
        catch (Exception e) { try { getContext().startActivity(i); } catch (Exception ignored) { } }
        hide();
    }
}
