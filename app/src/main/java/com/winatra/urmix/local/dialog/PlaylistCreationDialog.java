package com.winatra.urmix.local.dialog;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AlertDialog.Builder;
import androidx.appcompat.view.ContextThemeWrapper;
import androidx.core.content.ContextCompat;

import com.google.android.material.snackbar.Snackbar;
import com.winatra.urmix.NewPipeDatabase;
import com.winatra.urmix.R;
import com.winatra.urmix.database.stream.model.StreamEntity;
import com.winatra.urmix.databinding.DialogEditTextBinding;
import com.winatra.urmix.local.playlist.LocalPlaylistManager;
import com.winatra.urmix.util.ThemeHelper;

import java.util.List;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;

public final class PlaylistCreationDialog extends PlaylistDialog {

    /**
     * Create a new instance of {@link PlaylistCreationDialog}.
     *
     * @param streamEntities    a list of {@link StreamEntity} to be added to playlists
     * @return a new instance of {@link PlaylistCreationDialog}
     */
    public static PlaylistCreationDialog newInstance(final List<StreamEntity> streamEntities) {
        final PlaylistCreationDialog dialog = new PlaylistCreationDialog();
        dialog.setStreamEntities(streamEntities);
        return dialog;
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Dialog
    //////////////////////////////////////////////////////////////////////////*/

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable final Bundle savedInstanceState) {
        if (getStreamEntities() == null) {
            return super.onCreateDialog(savedInstanceState);
        }

        final int dialogTheme = ThemeHelper.getDialogTheme(requireContext());
        final DialogEditTextBinding dialogBinding = DialogEditTextBinding.inflate(
                LayoutInflater.from(new ContextThemeWrapper(requireContext(), dialogTheme)));
        dialogBinding.dialogEditText.setHint(R.string.name);
        dialogBinding.dialogEditText.setInputType(InputType.TYPE_CLASS_TEXT);
        dialogBinding.dialogEditText.requestFocus();

        final Activity hostActivity = getActivity();
        final LocalPlaylistManager playlistManager =
                new LocalPlaylistManager(NewPipeDatabase.getInstance(requireContext()));

        final Builder dialogBuilder = new Builder(requireContext(), dialogTheme)
                .setTitle(R.string.create_playlist)
                .setView(dialogBinding.getRoot())
                .setCancelable(true)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.create, (dialogInterface, i) -> {
                    final String name = dialogBinding.dialogEditText.getText().toString().trim();
                    if (name.isEmpty()) {
                        return;
                    }
                    final String message = getString(R.string.playlist_added_snackbar, name);
                    final Toast fallbackToast = Toast.makeText(
                            hostActivity, message, Toast.LENGTH_SHORT);

                    playlistManager.createPlaylistReturningId(name, getStreamEntities())
                            .observeOn(AndroidSchedulers.mainThread())
                            .subscribe(playlistId -> {
                                final View anchor = hostActivity != null
                                        ? hostActivity.findViewById(android.R.id.content) : null;
                                if (anchor != null) {
                                    Snackbar.make(anchor, message, Snackbar.LENGTH_LONG)
                                            .setAction(R.string.undo, v ->
                                                    playlistManager.deletePlaylist(playlistId)
                                                            .observeOn(
                                                                    AndroidSchedulers.mainThread())
                                                            .subscribe(() -> { }, err -> { }))
                                            .show();
                                } else {
                                    fallbackToast.show();
                                }
                            });
                });

        final AlertDialog dialog = dialogBuilder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }

        dialog.setOnShowListener(d -> {
            final Button positive = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
            final Button negative = dialog.getButton(DialogInterface.BUTTON_NEGATIVE);
            if (negative != null) {
                negative.setTextColor(
                        ContextCompat.getColor(requireContext(), R.color.urmix_accent_text));
            }
            if (positive != null) {
                final float density = requireContext().getResources().getDisplayMetrics().density;
                final GradientDrawable bg = new GradientDrawable();
                bg.setColor(ContextCompat.getColor(requireContext(), R.color.urmix_accent_fill));
                bg.setCornerRadius(24f * density);
                positive.setBackground(bg);
                positive.setPadding(
                        Math.round(18 * density), Math.round(8 * density),
                        Math.round(18 * density), Math.round(8 * density));
                positive.setTextColor(
                        ContextCompat.getColor(requireContext(), R.color.urmix_text));
                final boolean hasText = dialogBinding.dialogEditText.getText() != null
                        && !dialogBinding.dialogEditText.getText().toString().trim().isEmpty();
                positive.setEnabled(hasText);
                positive.setAlpha(hasText ? 1.0f : 0.45f);

                dialogBinding.dialogEditText.addTextChangedListener(new TextWatcher() {
                    @Override
                    public void beforeTextChanged(final CharSequence s, final int start,
                                                  final int count, final int after) { }

                    @Override
                    public void onTextChanged(final CharSequence s, final int start,
                                              final int before, final int count) {
                        final boolean nonEmpty = s != null && !s.toString().trim().isEmpty();
                        positive.setEnabled(nonEmpty);
                        positive.setAlpha(nonEmpty ? 1.0f : 0.45f);
                    }

                    @Override
                    public void afterTextChanged(final Editable s) { }
                });
            }
        });

        return dialog;
    }
}
