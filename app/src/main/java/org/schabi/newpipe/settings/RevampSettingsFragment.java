package org.schabi.newpipe.settings;

import android.content.Context;
import android.os.Bundle;
import android.util.Pair;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.preference.Preference;

import org.schabi.newpipe.R;
import org.schabi.newpipe.revamp.RevampNotInterested;

import java.util.List;

/**
 * NewPipe Revamp: every setting this version adds, in one screen.
 */
public class RevampSettingsFragment extends BasePreferenceFragment {
    @Override
    public void onCreatePreferences(final Bundle savedInstanceState, final String rootKey) {
        addPreferencesFromResourceRegistry();

        final Preference hidden = requirePreference(R.string.revamp_hidden_key);
        hidden.setOnPreferenceClickListener(p -> {
            showHidden(p);
            return true;
        });
        updateHiddenSummary(hidden);
    }

    private void updateHiddenSummary(final Preference hidden) {
        final Context ctx = requireContext();
        hidden.setSummary(getString(R.string.revamp_hidden_summary,
                RevampNotInterested.hiddenChannels(ctx).size(),
                RevampNotInterested.hiddenVideoCount(ctx)));
    }

    /* The channels of "No recomendar este canal": check the ones to recommend again. */
    private void showHidden(final Preference hidden) {
        final Context ctx = requireContext();
        final List<Pair<String, String>> channels = RevampNotInterested.hiddenChannels(ctx);
        final boolean anyVideo = RevampNotInterested.hiddenVideoCount(ctx) > 0;
        if (channels.isEmpty() && !anyVideo) {
            Toast.makeText(ctx, R.string.revamp_list_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] names = new String[channels.size() + (anyVideo ? 1 : 0)];
        for (int i = 0; i < channels.size(); i++) {
            names[i] = channels.get(i).second;
        }
        if (anyVideo) {
            names[channels.size()] = getString(R.string.revamp_hidden_videos);
        }
        final boolean[] checked = new boolean[names.length];
        new AlertDialog.Builder(ctx)
                .setTitle(R.string.revamp_hidden_dialog)
                .setMultiChoiceItems(names, checked, (d, which, on) -> checked[which] = on)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.revamp_hidden_restore, (d, w) -> {
                    for (int i = 0; i < channels.size(); i++) {
                        if (checked[i]) {
                            RevampNotInterested.restoreChannel(ctx, channels.get(i).first);
                        }
                    }
                    if (anyVideo && checked[channels.size()]) {
                        RevampNotInterested.restoreVideos(ctx);
                    }
                    if (isAdded()) {
                        updateHiddenSummary(hidden);
                    }
                })
                .show();
    }
}
