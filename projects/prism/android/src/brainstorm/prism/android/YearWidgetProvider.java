package brainstorm.prism.android;

/**
 * The legacy year entry.
 *
 * <p>Before 1.2.0 the year card was a provider of its own, and on a launcher that only offered the
 * first of the two it could not be placed at all. Cards are now chosen per widget by
 * {@link PrismWidgetConfig}, so this class exists for two reasons only: launchers that already list
 * it keep working, and any year card placed by 1.1.x keeps drawing a year after the upgrade.</p>
 */
public class YearWidgetProvider extends PrismWidgetProvider {

    @Override
    int defaultKind() {
        return Settings.YEAR;
    }
}
