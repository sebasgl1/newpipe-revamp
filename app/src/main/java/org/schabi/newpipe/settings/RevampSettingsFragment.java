package org.schabi.newpipe.settings;

import android.os.Bundle;

/**
 * NewPipe Revamp: every setting this version adds, in one screen.
 */
public class RevampSettingsFragment extends BasePreferenceFragment {
    @Override
    public void onCreatePreferences(final Bundle savedInstanceState, final String rootKey) {
        addPreferencesFromResourceRegistry();
    }
}
