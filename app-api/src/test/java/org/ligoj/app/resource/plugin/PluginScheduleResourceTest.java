package org.ligoj.app.resource.plugin;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.reflect.FieldUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.ligoj.app.resource.plugin.repository.Artifact;
import org.ligoj.bootstrap.core.resource.BusinessException;
import org.ligoj.bootstrap.core.validation.ValidationJsonException;
import org.ligoj.bootstrap.model.system.SystemPlugin;
import org.ligoj.bootstrap.resource.system.configuration.ConfigurationResource;
import org.ligoj.bootstrap.resource.system.session.ApplicationSettings;
import org.ligoj.bootstrap.resource.system.session.SessionSettings;
import org.ligoj.bootstrap.core.plugin.PluginVo;
import org.mockito.ArgumentCaptor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.support.CronTrigger;

/**
 * Test class of {@link PluginScheduleResource}, with an in-memory configuration.
 */
class PluginScheduleResourceTest {

	private PluginScheduleResource resource;
	private SystemPluginResource plugins;
	private ConfigurationResource configuration;
	private Map<String, String> store;

	@BeforeEach
	void prepare() throws IllegalAccessException, IOException {
		store = new HashMap<>();
		configuration = mock(ConfigurationResource.class);
		when(configuration.get(anyString())).thenAnswer(i -> store.get(i.getArgument(0, String.class)));
		when(configuration.get(anyString(), anyString()))
				.thenAnswer(i -> store.getOrDefault(i.getArgument(0, String.class), i.getArgument(1, String.class)));
		doAnswer(i -> store.put(i.getArgument(0, String.class), i.getArgument(1, String.class))).when(configuration)
				.put(anyString(), anyString(), anyBoolean());
		doAnswer(i -> store.remove(i.getArgument(0, String.class))).when(configuration).delete(anyString());
		plugins = mock(SystemPluginResource.class);
		// By default the repository answers
		when(plugins.getLastPluginVersions(anyString())).thenReturn(Map.of("plugin-a", mock(Artifact.class)));
		resource = new PluginScheduleResource();
		FieldUtils.writeField(resource, "pluginResource", plugins, true);
		FieldUtils.writeField(resource, "configuration", configuration, true);
		resource.init();
	}

	@AfterEach
	void destroy() {
		resource.destroy();
	}

	private PluginVo vo(final String artifact, final String newVersion, final String latestLocalVersion) {
		final var plugin = new SystemPlugin();
		plugin.setArtifact(artifact);
		plugin.setVersion("1.0.0");
		final var vo = new LigojPluginVo();
		vo.setId(artifact);
		vo.setPlugin(plugin);
		vo.setNewVersion(newVersion);
		vo.setLatestLocalVersion(latestLocalVersion);
		return vo;
	}

	private PluginScheduleEditionVo edition(final boolean check, final boolean update, final boolean maintenance) {
		final var vo = new PluginScheduleEditionVo();
		vo.setCheckEnabled(check);
		vo.setCheckCron("0 30 2 * * *");
		vo.setUpdateEnabled(update);
		vo.setMaintenanceEnabled(maintenance);
		vo.setMaintenanceCron("0 0 5 * * SAT");
		return vo;
	}

	@Test
	void getDefaults() throws IOException {
		when(plugins.findAll("central")).thenReturn(List.of(vo("plugin-a", null, null)));
		final var vo = resource.get();
		Assertions.assertFalse(vo.isCheckEnabled());
		Assertions.assertEquals(PluginScheduleResource.DEFAULT_CHECK_CRON, vo.getCheckCron());
		Assertions.assertFalse(vo.isUpdateEnabled());
		Assertions.assertFalse(vo.isMaintenanceEnabled());
		Assertions.assertEquals(PluginScheduleResource.DEFAULT_MAINTENANCE_CRON, vo.getMaintenanceCron());
		Assertions.assertEquals("central", vo.getRepository());
		Assertions.assertNull(vo.getNextCheck());
		Assertions.assertNull(vo.getNextMaintenance());
		Assertions.assertNull(vo.getLastCheck());
		Assertions.assertTrue(vo.getAvailableUpdates().isEmpty());
		Assertions.assertEquals(0, vo.getStagedUpdates());
	}

	@Test
	void updateInvalidCron() {
		final var vo = edition(true, false, false);
		vo.setCheckCron("every day");
		Assertions.assertEquals("checkCron",
				Assertions.assertThrows(ValidationJsonException.class, () -> resource.update(vo)).getErrors().keySet()
						.iterator().next());
		Assertions.assertTrue(store.isEmpty());
	}

	@Test
	void updateNoCron() {
		final var vo = edition(true, false, true);
		vo.setMaintenanceCron(null);
		Assertions.assertEquals("maintenanceCron",
				Assertions.assertThrows(ValidationJsonException.class, () -> resource.update(vo)).getErrors().keySet()
						.iterator().next());
		Assertions.assertTrue(store.isEmpty());
	}

	@Test
	void rescheduleInvalidStoredCron() {
		// Written by another way than this resource: ignored, the other job is still scheduled
		final var scheduler = replaceScheduler();
		store.put(PluginScheduleResource.CONF_CHECK, "true");
		store.put(PluginScheduleResource.CONF_CHECK_CRON, "every day");
		store.put(PluginScheduleResource.CONF_MAINTENANCE, "true");
		resource.reschedule();
		verify(scheduler, times(1)).schedule(any(Runnable.class), eq(new CronTrigger(PluginScheduleResource.DEFAULT_MAINTENANCE_CRON)));
		verify(scheduler, never()).schedule(any(Runnable.class), eq(new CronTrigger(PluginScheduleResource.DEFAULT_CHECK_CRON)));
		final var check = resource.getScheduledTasks().getFirst();
		Assertions.assertEquals("every day", check.getExpression());
		Assertions.assertNull(check.getNextExecution());
	}

	@Test
	void notStarted() throws IllegalAccessException {
		// Neither started, nor scheduled: nothing to do and nothing to stop
		final var resource = new PluginScheduleResource();
		FieldUtils.writeField(resource, "configuration", configuration, true);
		store.put(PluginScheduleResource.CONF_CHECK, "true");
		resource.reschedule();
		Assertions.assertNull(FieldUtils.readField(resource, "checkTask", true));
		Assertions.assertDoesNotThrow(resource::destroy);
	}

	/**
	 * Replace the started scheduler by a mock one, to run the scheduled jobs on demand.
	 */
	private ThreadPoolTaskScheduler replaceScheduler() {
		resource.destroy();
		final var scheduler = mock(ThreadPoolTaskScheduler.class);
		Assertions.assertDoesNotThrow(() -> FieldUtils.writeField(resource, "scheduler", scheduler, true));
		return scheduler;
	}

	@Test
	void scheduledCheck() throws IOException {
		final var scheduler = replaceScheduler();
		store.put(PluginScheduleResource.CONF_CHECK, "true");
		resource.reschedule();
		final var job = ArgumentCaptor.forClass(Runnable.class);
		verify(scheduler).schedule(job.capture(), eq(new CronTrigger(PluginScheduleResource.DEFAULT_CHECK_CRON)));

		// The state is read by the job itself, so while it is running
		final var running = new ArrayList<String>();
		when(plugins.findAll("central")).thenAnswer(_ -> {
			running.add(resource.getScheduledTasks().getFirst().getStatus());
			return List.of(vo("plugin-a", "2.0.0", null));
		});
		job.getValue().run();
		Assertions.assertEquals(List.of("running"), running);
		Assertions.assertEquals("plugin-a:2.0.0", store.get(PluginScheduleResource.CONF_CHECK_UPDATES));
		Assertions.assertEquals("succeeded", resource.getScheduledTasks().getFirst().getLastStatus());
		Assertions.assertEquals("scheduled", resource.getScheduledTasks().getFirst().getStatus());

		// A failure does not stop the next executions: recorded, not thrown
		when(plugins.getLastPluginVersions("central")).thenReturn(Map.of());
		Assertions.assertDoesNotThrow(() -> job.getValue().run());
		Assertions.assertEquals("failed", resource.getScheduledTasks().getFirst().getLastStatus());
		Assertions.assertEquals("plugin-repository-unreadable", resource.getScheduledTasks().getFirst().getLastError());
	}

	@Test
	void updateSchedules() throws IOException {
		when(plugins.findAll("central")).thenReturn(List.of());
		resource.update(edition(true, true, true));
		Assertions.assertEquals("true", store.get(PluginScheduleResource.CONF_CHECK));
		Assertions.assertEquals("0 30 2 * * *", store.get(PluginScheduleResource.CONF_CHECK_CRON));
		Assertions.assertEquals("true", store.get(PluginScheduleResource.CONF_UPDATE));
		Assertions.assertEquals("true", store.get(PluginScheduleResource.CONF_MAINTENANCE));
		Assertions.assertEquals("0 0 5 * * SAT", store.get(PluginScheduleResource.CONF_MAINTENANCE_CRON));
		var state = resource.get();
		Assertions.assertNotNull(state.getNextCheck());
		Assertions.assertNotNull(state.getNextMaintenance());
		Assertions.assertTrue(state.isUpdateEnabled());

		// The automatic update requires the check: stored as disabled otherwise
		resource.update(edition(false, true, false));
		Assertions.assertEquals("false", store.get(PluginScheduleResource.CONF_UPDATE));
		state = resource.get();
		Assertions.assertNull(state.getNextCheck());
		Assertions.assertNull(state.getNextMaintenance());
		Assertions.assertFalse(state.isUpdateEnabled());
	}

	@Test
	void checkRecordsUpdatesAndDownloadsWhenEnabled() throws IOException {
		store.put(PluginScheduleResource.CONF_CHECK, "true");
		store.put(PluginScheduleResource.CONF_UPDATE, "true");
		// plugin-a: newer version; plugin-b: newer version already staged; plugin-c: up to date
		when(plugins.findAll("central"))
				.thenReturn(List.of(vo("plugin-a", "2.0.0", null), vo("plugin-b", "1.5.0", "1.5.0"), vo("plugin-c", null, null)));
		Assertions.assertEquals(Map.of("plugin-a", "2.0.0"), resource.check());
		verify(plugins).invalidateLastPluginVersions("central");
		verify(plugins).install("plugin-a", "2.0.0", "central", true);
		verify(plugins, never()).install("plugin-b", "1.5.0", "central", true);
		Assertions.assertEquals("plugin-a:2.0.0", store.get(PluginScheduleResource.CONF_CHECK_UPDATES));
		Assertions.assertTrue(Long.parseLong(store.get(PluginScheduleResource.CONF_CHECK_LAST)) > 0);
		Assertions.assertEquals(Map.of("plugin-a", "2.0.0"), resource.get().getAvailableUpdates());
		Assertions.assertNotNull(resource.get().getLastCheck());
	}

	@Test
	void checkDownloadFailure() throws IOException {
		store.put(PluginScheduleResource.CONF_CHECK, "true");
		store.put(PluginScheduleResource.CONF_UPDATE, "true");
		when(plugins.findAll("central")).thenReturn(List.of(vo("plugin-a", "2.0.0", null), vo("plugin-b", "3.0.0", null)));
		doThrow(new ValidationJsonException("artifact", "cannot-be-installed")).when(plugins).install("plugin-a", "2.0.0", "central", true);

		// The other plug-ins are downloaded, and the failed one stays available
		Assertions.assertEquals(Map.of("plugin-a", "2.0.0", "plugin-b", "3.0.0"), resource.check());
		verify(plugins).install("plugin-b", "3.0.0", "central", true);
		Assertions.assertEquals("plugin-a:2.0.0,plugin-b:3.0.0", store.get(PluginScheduleResource.CONF_CHECK_UPDATES));
	}

	@Test
	void checkNowWithDisabledAutomation() throws IOException {
		// The automatic update depends on the automatic check: a manual check downloads nothing without it
		store.put(PluginScheduleResource.CONF_UPDATE, "true");
		when(plugins.findAll("central")).thenReturn(List.of(vo("plugin-a", "2.0.0", null)));
		Assertions.assertEquals(Map.of("plugin-a", "2.0.0"), resource.checkNow().getAvailableUpdates());
		verify(plugins, never()).install(anyString(), anyString(), anyString(), anyBoolean());
	}

	@Test
	void checkWithoutAutomaticUpdate() throws IOException {
		store.put(PluginScheduleResource.CONF_CHECK, "true");
		store.put(PluginScheduleResource.CONF_CHECK_UPDATES, "plugin-old:0.1");
		when(plugins.findAll("central")).thenReturn(List.of(vo("plugin-a", "2.0.0", null)));
		Assertions.assertEquals(Map.of("plugin-a", "2.0.0"), resource.check());
		verify(plugins, never()).install(anyString(), anyString(), anyString(), anyBoolean());

		// No newer version: the previous result is cleared
		when(plugins.findAll("central")).thenReturn(List.of(vo("plugin-a", null, null)));
		Assertions.assertTrue(resource.check().isEmpty());
		Assertions.assertNull(store.get(PluginScheduleResource.CONF_CHECK_UPDATES));
	}

	@Test
	void checkFailsOnUnreadableRepository() throws IOException {
		store.put(PluginScheduleResource.CONF_CHECK_UPDATES, "plugin-old:0.1");
		store.put(PluginScheduleResource.CONF_CHECK_LAST, "123");
		// An unreachable repository reads as no version at all: never reported as "up to date"
		when(plugins.getLastPluginVersions("central")).thenReturn(Map.of());
		final var e = Assertions.assertThrows(BusinessException.class, () -> resource.checkNow());
		Assertions.assertEquals("plugin-repository-unreadable", e.getMessage());
		Assertions.assertArrayEquals(new Object[] { "central" }, e.getParameters());
		verify(plugins).invalidateLastPluginVersions("central");
		verify(plugins, never()).findAll(anyString());

		// The previous result is kept, the failure recorded
		Assertions.assertEquals("plugin-old:0.1", store.get(PluginScheduleResource.CONF_CHECK_UPDATES));
		Assertions.assertEquals("123", store.get(PluginScheduleResource.CONF_CHECK_LAST));
		final var task = resource.getScheduledTasks().getFirst();
		Assertions.assertEquals("failed", task.getLastStatus());
		Assertions.assertEquals("plugin-repository-unreadable", task.getLastError());
	}

	@Test
	void maintenanceRestartsOnlyWithStagedUpdates() throws IOException {
		when(plugins.findAll("central")).thenReturn(List.of(vo("plugin-a", null, null)));
		resource.maintenance();
		verify(plugins, never()).restart();

		when(plugins.findAll("central")).thenReturn(List.of(vo("plugin-a", "2.0.0", "2.0.0")));
		Assertions.assertEquals(1, resource.get().getStagedUpdates());
		resource.maintenance();
		verify(plugins).restart();
	}

	@Test
	void maintenanceRestartFailure() throws IOException {
		when(plugins.findAll("central")).thenReturn(List.of(vo("plugin-a", "2.0.0", "2.0.0")));
		doThrow(new IllegalStateException("restart refused")).when(plugins).restart();
		Assertions.assertDoesNotThrow(() -> resource.maintenance());
		final var task = resource.getScheduledTasks().get(1);
		Assertions.assertEquals("failed", task.getLastStatus());
		Assertions.assertEquals("restart refused", task.getLastError());
	}

	@Test
	void scheduledTasks() throws IOException {
		when(plugins.findAll("central")).thenReturn(List.of());
		// Disabled by default
		var tasks = resource.getScheduledTasks();
		Assertions.assertEquals(2, tasks.size());
		Assertions.assertEquals("plugin-check", tasks.getFirst().getId());
		Assertions.assertEquals("PluginScheduleResource", tasks.getFirst().getBean());
		Assertions.assertEquals("check", tasks.getFirst().getMethod());
		Assertions.assertEquals("cron", tasks.getFirst().getTrigger());
		Assertions.assertEquals(PluginScheduleResource.DEFAULT_CHECK_CRON, tasks.getFirst().getExpression());
		Assertions.assertEquals("disabled", tasks.getFirst().getStatus());
		Assertions.assertNull(tasks.getFirst().getNextExecution());
		Assertions.assertNull(tasks.getFirst().getLastExecution());
		Assertions.assertEquals("plugin-maintenance", tasks.get(1).getId());

		// Enabled: scheduled with a next execution
		resource.update(edition(true, false, true));
		tasks = resource.getScheduledTasks();
		Assertions.assertEquals("scheduled", tasks.getFirst().getStatus());
		Assertions.assertNotNull(tasks.getFirst().getNextExecution());
		Assertions.assertEquals("0 30 2 * * *", tasks.getFirst().getExpression());
		Assertions.assertEquals("scheduled", tasks.get(1).getStatus());

		// A manual check records the last execution and its result
		resource.checkNow();
		tasks = resource.getScheduledTasks();
		Assertions.assertNotNull(tasks.getFirst().getLastExecution());
		Assertions.assertEquals("succeeded", tasks.getFirst().getLastStatus());
		Assertions.assertNull(tasks.getFirst().getLastError());

		// A failure is recorded too
		when(plugins.findAll("central")).thenThrow(new IOException("repository down"));
		Assertions.assertThrows(IOException.class, () -> resource.checkNow());
		tasks = resource.getScheduledTasks();
		Assertions.assertEquals("failed", tasks.getFirst().getLastStatus());
		Assertions.assertEquals("repository down", tasks.getFirst().getLastError());
		// The maintenance failure (findAll) is swallowed by the scheduler wrapper but tracked
		resource.maintenance();
		Assertions.assertEquals("succeeded", resource.getScheduledTasks().get(1).getLastStatus());
	}

	@Test
	void decorate() throws IllegalAccessException {
		store.put(PluginScheduleResource.CONF_CHECK_UPDATES, "plugin-a:2.0.0,plugin-b:3.0.0");
		final var settings = new SessionSettings();
		FieldUtils.writeDeclaredField(settings, "applicationSettings", new ApplicationSettings(), true);
		resource.decorate(settings);
		Assertions.assertEquals("plugin-a:2.0.0,plugin-b:3.0.0",
				settings.getApplicationSettings().getData().get(PluginScheduleResource.SESSION_UPDATES));
	}

	@Test
	void updatesFormat() {
		Assertions.assertEquals(Map.of("plugin-a", "2.0.0", "plugin-b", "3.0.0-SNAPSHOT"),
				PluginScheduleResource.parseUpdates(" plugin-a:2.0.0 , plugin-b:3.0.0-SNAPSHOT,,broken"));
		Assertions.assertTrue(PluginScheduleResource.parseUpdates(null).isEmpty());
		// The last version of an artifact is kept
		Assertions.assertEquals(Map.of("plugin-a", "2.0.0"), PluginScheduleResource.parseUpdates("plugin-a:1.0.0,plugin-a:2.0.0"));
		Assertions.assertEquals("plugin-a:2.0.0,plugin-b:3.0.0", PluginScheduleResource
				.formatUpdates(PluginScheduleResource.parseUpdates("plugin-b:3.0.0,plugin-a:2.0.0")));
		Assertions.assertNull(PluginScheduleResource.next("not a cron"));
		Assertions.assertNull(PluginScheduleResource.next(null));
		// A valid expression without any matching date: the 30th of February
		Assertions.assertNull(PluginScheduleResource.next("0 0 0 30 2 *"));
		Assertions.assertNotNull(PluginScheduleResource.next("0 0 3 * * *"));
	}
}
