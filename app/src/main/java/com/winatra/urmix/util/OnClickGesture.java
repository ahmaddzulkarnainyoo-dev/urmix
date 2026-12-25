package com.winatra.urmix.util;

import androidx.recyclerview.widget.RecyclerView;

public interface OnClickGesture<T> {
    void selected(T selectedItem);

    default void quickPlay(final T selectedItem) {
        selected(selectedItem);
    }

    default void held(final T selectedItem) {
        // Optional gesture
    }

    default void drag(final T selectedItem, final RecyclerView.ViewHolder viewHolder) {
        // Optional gesture
    }
}
