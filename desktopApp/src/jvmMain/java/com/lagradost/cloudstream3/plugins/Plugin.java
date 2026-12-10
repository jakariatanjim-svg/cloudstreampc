package com.lagradost.cloudstream3.plugins;

import android.content.Context;
import android.content.res.Resources;

import kotlin.jvm.functions.Function1;
import kotlin.Unit;

/**
 * Extensions built against older CloudStream releases extend this class, which the
 * project later renamed to {@link BasePlugin}. Three things have to match for those
 * files: the old {@code load(context)} entry point, the fields the old class carried,
 * and the stability field the Compose compiler left on it, which their initialiser
 * reads before anything else runs.
 */
public abstract class Plugin extends BasePlugin {

    /** Compose stability bitmask; older plugins read it while their class initialises. */
    public static final int $stable = 0;

    /** Old extensions take their context here instead of overriding the plain load(). */
    public void load(Context context) throws Throwable {
        super.load();
    }

    @Override
    public void load() throws Throwable {
        load(activity != null ? activity : new Context());
    }

    /** Set by extensions that ship their own resources. */
    public Resources resources;

    /** The context handed to an extension that still asks for one. */
    public Context activity;

    /** A settings screen the extension can offer; it cannot be shown here. */
    public Function1<Context, Unit> openSettings;
}
