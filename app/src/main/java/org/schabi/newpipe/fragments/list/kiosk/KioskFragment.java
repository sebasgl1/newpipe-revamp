/*
 * SPDX-FileCopyrightText: 2017-2024 NewPipe contributors <https://newpipe.net>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.fragments.list.kiosk;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;

import com.evernote.android.state.State;

import org.schabi.newpipe.R;
import org.schabi.newpipe.error.ErrorInfo;
import org.schabi.newpipe.error.UserAction;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.exceptions.ExtractionException;
import org.schabi.newpipe.extractor.kiosk.KioskInfo;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandlerFactory;
import org.schabi.newpipe.extractor.localization.ContentCountry;
import org.schabi.newpipe.extractor.services.media_ccc.extractors.MediaCCCLiveStreamKiosk;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.fragments.list.BaseListInfoFragment;
import org.schabi.newpipe.util.ExtractorHelper;
import org.schabi.newpipe.util.KioskTranslator;
import org.schabi.newpipe.util.Localization;
import org.schabi.newpipe.util.ThemeHelper;
import org.schabi.newpipe.revamp.RevampHistoryShelf;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import io.reactivex.rxjava3.core.Single;

public class KioskFragment extends BaseListInfoFragment<StreamInfoItem, KioskInfo> {
    @State
    String kioskId = "";
    String kioskTranslatedName;
    @State
    ContentCountry contentCountry;

    /*//////////////////////////////////////////////////////////////////////////
    // Views
    //////////////////////////////////////////////////////////////////////////*/

    public static KioskFragment getInstance(final int serviceId) throws ExtractionException {
        return getInstance(serviceId, NewPipe.getService(serviceId)
                .getKioskList().getDefaultKioskId());
    }

    public static KioskFragment getInstance(final int serviceId, final String kioskId)
            throws ExtractionException {
        final KioskFragment instance = new KioskFragment();
        final StreamingService service = NewPipe.getService(serviceId);
        final ListLinkHandlerFactory kioskLinkHandlerFactory = service.getKioskList()
                .getListLinkHandlerFactoryByType(kioskId);
        instance.setInitialData(serviceId,
                kioskLinkHandlerFactory.fromId(kioskId).getUrl(), kioskId);
        instance.kioskId = kioskId;
        return instance;
    }

    public KioskFragment() {
        super(UserAction.REQUESTED_KIOSK);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // LifeCycle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        kioskTranslatedName = KioskTranslator.getTranslatedKioskName(kioskId, activity);
        name = kioskTranslatedName;
        contentCountry = Localization.getPreferredContentCountry(requireContext());
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!Localization.getPreferredContentCountry(requireContext()).equals(contentCountry)) {
            reloadContent();
        }
        if (useAsFrontPage && activity != null) {
            try {
                setTitle(kioskTranslatedName);
            } catch (final Exception e) {
                showSnackBarError(new ErrorInfo(e, UserAction.UI_ERROR, "Setting kiosk title"));
            }
        }
    }

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_kiosk, container, false);
    }

    @Override
    protected void initViews(final View rootView, final Bundle savedInstanceState) {
        super.initViews(rootView, savedInstanceState);
        setupRevampChips(rootView);
    }

    /** Revamp: "Seguir viendo" (videos left half-way) at the top of Inicio. */
    @Nullable
    private RevampHistoryShelf revampShelf;

    @Override
    protected Supplier<View> getListHeaderSupplier() {
        if (!useAsFrontPage) {
            return null;
        }
        if (revampShelf != null) {
            revampShelf.dispose();
        }
        revampShelf = RevampHistoryShelf.create(requireContext(), itemsList, getFM(), true,
                getString(R.string.revamp_continue_watching), null);
        final View header = revampShelf.getView();
        return () -> header;
    }

    @Override
    public void onDestroyView() {
        if (revampShelf != null) {
            revampShelf.dispose();
            revampShelf = null;
        }
        super.onDestroyView();
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Revamp: chips de temas (cada kiosco del servicio: Tendencias, Música, Juegos…)
    //////////////////////////////////////////////////////////////////////////*/

    private void setupRevampChips(@Nullable final View rootView) {
        if (rootView == null) {
            return;
        }
        final View scroll = rootView.findViewById(R.id.revamp_kiosk_chips_scroll);
        final LinearLayout row = rootView.findViewById(R.id.revamp_kiosk_chips);
        if (scroll == null || row == null) {
            return;
        }
        row.removeAllViews();
        final List<String> ids = new ArrayList<>();
        try {
            if (serviceId >= 0) {
                ids.addAll(NewPipe.getService(serviceId).getKioskList().getAvailableKiosks());
            }
        } catch (final ExtractionException e) {
            ids.clear();
        }
        if (ids.size() < 2) {
            scroll.setVisibility(View.GONE);
            return;
        }
        scroll.setVisibility(View.VISIBLE);
        final Context ctx = rootView.getContext();
        final float dp = ctx.getResources().getDisplayMetrics().density;
        final int strong = ThemeHelper.resolveColorFromAttr(ctx, R.attr.actionColor);
        final int bg = ThemeHelper.resolveColorFromAttr(ctx, android.R.attr.windowBackground);
        final int chip = ThemeHelper.resolveColorFromAttr(ctx, R.attr.revamp_chip_color);
        for (final String id : ids) {
            final boolean selected = id.equals(kioskId);
            final TextView view = new TextView(ctx);
            view.setText(KioskTranslator.getTranslatedKioskName(id, ctx));
            view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            view.setTypeface(Typeface.DEFAULT_BOLD);
            view.setGravity(Gravity.CENTER);
            view.setSingleLine(true);
            view.setPadding((int) (12 * dp), 0, (int) (12 * dp), 0);
            view.setTextColor(selected ? bg : strong);
            final GradientDrawable shape = new GradientDrawable();
            shape.setCornerRadius(8 * dp);
            shape.setColor(selected ? strong : chip);
            view.setBackground(shape);
            final LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, (int) (32 * dp));
            params.setMarginEnd((int) (8 * dp));
            view.setLayoutParams(params);
            view.setOnClickListener(v -> selectRevampKiosk(id));
            row.addView(view);
        }
    }

    private void selectRevampKiosk(final String id) {
        if (id.equals(kioskId)) {
            return;
        }
        try {
            url = NewPipe.getService(serviceId).getKioskList()
                    .getListLinkHandlerFactoryByType(id).fromId(id).getUrl();
        } catch (final ExtractionException e) {
            showSnackBarError(new ErrorInfo(e, UserAction.REQUESTED_KIOSK, "Switching kiosk"));
            return;
        }
        kioskId = id;
        kioskTranslatedName = KioskTranslator.getTranslatedKioskName(id, requireContext());
        name = kioskTranslatedName;
        if (currentWorker != null) {
            currentWorker.dispose();
        }
        currentInfo = null;
        currentNextPage = null;
        setupRevampChips(getView());
        reloadContent();
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Menu
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onCreateOptionsMenu(@NonNull final Menu menu,
                                    @NonNull final MenuInflater inflater) {
        super.onCreateOptionsMenu(menu, inflater);
        final ActionBar supportActionBar = activity.getSupportActionBar();
        if (supportActionBar != null && useAsFrontPage) {
            supportActionBar.setDisplayHomeAsUpEnabled(false);
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Load and handle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public Single<KioskInfo> loadResult(final boolean forceReload) {
        contentCountry = Localization.getPreferredContentCountry(requireContext());
        return ExtractorHelper.getKioskInfo(serviceId, url, forceReload);
    }

    @Override
    public Single<ListExtractor.InfoItemsPage<StreamInfoItem>> loadMoreItemsLogic() {
        return ExtractorHelper.getMoreKioskItems(serviceId, url, currentNextPage);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Contract
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void handleResult(@NonNull final KioskInfo result) {
        super.handleResult(result);

        name = kioskTranslatedName;
        setTitle(kioskTranslatedName);
        setupRevampChips(getView());
    }

    @Override
    public void showEmptyState() {
        // show "no live streams" for live stream kiosk
        super.showEmptyState();
        if (MediaCCCLiveStreamKiosk.KIOSK_ID.equals(currentInfo.getId())
                && ServiceList.MediaCCC.getServiceId() == currentInfo.getServiceId()) {
            setEmptyStateMessage(R.string.no_live_streams);
        }
    }
}
