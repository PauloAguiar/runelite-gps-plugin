package gps;

import java.util.*;
import java.util.concurrent.*;

/** Drives the same independent live and gear requests as the sidebar. */
final class TestRoutePages {
	static RouteOption fastestUsable(List<RouteOption> routes, java.util.function.Predicate<RouteOption> reaches) {
		return routes.stream().filter(route -> !route.needsHost()).filter(reaches).min(RouteOption.BY_COST).orElse(null);
	}

	static List<RouteOption> load(AlternativeRoutesService service, int start, Set<Integer> ends,
		Set<TeleportMethod> excluded, AlternativeRoutesMode mode, int limit, boolean loop, int tolerance,
		AlternativeRoutesService.ResultListener observer) throws Exception {
		return load(service, start, ends, excluded, mode, limit, loop ? start : WorldPointUtil.UNDEFINED, tolerance, observer);
	}

	static List<RouteOption> load(AlternativeRoutesService service, int start, Set<Integer> ends,
		Set<TeleportMethod> excluded, AlternativeRoutesMode mode, int limit, int returnTile, int tolerance,
		AlternativeRoutesService.ResultListener observer) throws Exception {
		var live = new CompletableFuture<List<RouteOption>>();
		var liveMode = mode.showsPlanningRoutes() ? AlternativeRoutesMode.OWNED_WITH_BANK : mode;
		service.generate(start, ends, excluded, liveMode, limit, 3, returnTile, tolerance, (routes, catalog, unavailable, done) -> {
			if (observer != null) observer.onUpdate(routes, catalog, unavailable, done);
			if (done) live.complete(routes);
		});
		List<RouteOption> page = new ArrayList<>(live.get(60, TimeUnit.SECONDS));
		if (mode.showsPlanningRoutes()) {
			var gear = new CompletableFuture<List<RouteOption>>();
			service.generateGear(start, ends, excluded, mode == AlternativeRoutesMode.ALL_EVERYTHING, limit, 3, returnTile, tolerance,
				(routes, catalog, unavailable, done) -> { if (done) gear.complete(routes); });
			page.addAll(gear.get(60, TimeUnit.SECONDS));
		}
		return page;
	}
}
