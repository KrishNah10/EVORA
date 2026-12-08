import { DEFAULT_PLANNER_INPUT, useUiStore } from '../store/uiStore';

describe('uiStore', () => {
  beforeEach(() => {
    useUiStore.setState({
      plannerInput: { ...DEFAULT_PLANNER_INPUT },
      stationViewMode: 'list',
      connectorFilter: null,
      minPowerKwFilter: null,
      specCategoryFilter: 'FOUR_WHEELER',
      activeJourneyId: null,
      notice: null,
    });
  });

  test('updates and resets transient planner inputs cleanly', () => {
    useUiStore.getState().setPlannerField('originName', 'Ernakulam');
    useUiStore.getState().setPlannerField('initialSocPct', '92');

    expect(useUiStore.getState().plannerInput.originName).toBe('Ernakulam');
    expect(useUiStore.getState().plannerInput.initialSocPct).toBe('92');

    useUiStore.getState().resetPlannerInput();
    expect(useUiStore.getState().plannerInput).toEqual(DEFAULT_PLANNER_INPUT);
  });

  test('manages station view mode and filters without persisting connectivity or durable drafts', () => {
    useUiStore.getState().setStationViewMode('map');
    useUiStore.getState().setConnectorFilter('CCS2');
    useUiStore.getState().setMinPowerKwFilter(60);

    const s = useUiStore.getState();
    expect(s.stationViewMode).toBe('map');
    expect(s.connectorFilter).toBe('CCS2');
    expect(s.minPowerKwFilter).toBe(60);

    s.resetStationFilters();
    expect(useUiStore.getState().connectorFilter).toBeNull();
    expect(useUiStore.getState().minPowerKwFilter).toBeNull();
  });

  test('shows and dismisses transient UI notices', () => {
    useUiStore.getState().showNotice('warning', 'Target SoC below reserve');
    const notice = useUiStore.getState().notice;
    expect(notice?.tone).toBe('warning');
    expect(notice?.message).toBe('Target SoC below reserve');

    useUiStore.getState().dismissNotice();
    expect(useUiStore.getState().notice).toBeNull();
  });
});
