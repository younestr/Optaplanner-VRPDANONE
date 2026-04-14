const colors = [
  'aqua',
  'aquamarine',
  'blue',
  'blueviolet',
  'chocolate',
  'cornflowerblue',
  'crimson',
  'forestgreen',
  'gold',
  'lawngreen',
  'limegreen',
  'maroon',
  'mediumvioletred',
  'orange',
  'slateblue',
  'tomato',
];
let autoRefreshCount = 0;
let autoRefreshIntervalId = null;

let initialized = false;
let selectedVehicleFilter = 'ALL';
let lastSolution = null;
let vehicleFilter = null;
let routeRenderVersion = 0;

const depotByIdMap = new Map();
const customerByIdMap = new Map();
const osrmRouteCache = new Map();

const OSRM_ROUTE_BASE_URL = 'https://tms.rimtrack.com/osrm/route/v1/driving/';

const solveButton = $('#solveButton');
const stopSolvingButton = $('#stopSolvingButton');
const loadRandomButton = $('#loadRandomButton');
const loadExcelButton = $('#loadExcelButton');
const excelFileInput = $('#excelFileInput');
const vehiclesTable = $('#vehicles');
const depotsTable = $('#depots');

const colorById = (i) => colors[i % colors.length];
const colorByVehicle = (vehicle) => vehicle === null ? null : colorById(vehicle.id);
const colorByDepot = (depot) => depot === null ? null : colorById(depot.id);

const defaultIcon = new L.Icon.Default();

const fetchHeaders = {
  headers: {
    'Content-Type': 'application/json',
    'Accept': 'application/json',
  },
};

const formatDistance = (distanceInMeters) => `${Math.floor(distanceInMeters / 1000)}km ${distanceInMeters % 1000}m`;

const formatNumber = (value) => Number.isFinite(value) ? value : 0;

const normalizeMilkType = (milkType) => {
  if (milkType == null) {
    return 'UNKNOWN';
  }
  return String(milkType).trim().toUpperCase();
};

const normalizeVoltage = (voltage) => {
  if (voltage == null) {
    return 'UNKNOWN';
  }
  return String(voltage).trim().toUpperCase();
};

const getVehicleMilkStats = (vehicle) => {
  const customerList = vehicle.customerList || [];
  const milkDemandByType = new Map();
  let totalMilkDemand = 0;

  customerList.forEach((customer) => {
    const milkType = normalizeMilkType(customer.milkType);
    const demand = Number(customer.demand || 0);
    totalMilkDemand += demand;
    milkDemandByType.set(milkType, (milkDemandByType.get(milkType) || 0) + demand);
  });

  const entries = Array.from(milkDemandByType.entries()).sort((a, b) => b[1] - a[1]);
  const dominantMilkType = entries.length ? entries[0][0] : '-';
  const dominantMilkDemand = entries.length ? entries[0][1] : 0;
  const minorityMilkDemand = Math.max(0, totalMilkDemand - dominantMilkDemand);
  const mixPercent = totalMilkDemand > 0 ? Math.round((minorityMilkDemand / totalMilkDemand) * 100) : 0;
  const isMixed = minorityMilkDemand > 0;

  return {
    totalMilkDemand,
    dominantMilkType,
    dominantMilkDemand,
    minorityMilkDemand,
    mixPercent,
    isMixed,
    milkDemandByType: entries,
  };
};

const isVoltageCompatible = (vehicle, customer) => {
  const vehicleVoltage = normalizeVoltage(vehicle.voltageCapability);
  const customerVoltage = normalizeVoltage(customer.voltage);
  return vehicleVoltage === 'V380' || customerVoltage === 'V220';
};

const getVehicleVoltageViolationCount = (vehicle) => {
  const customerList = vehicle.customerList || [];
  return customerList.filter((customer) => !isVoltageCompatible(vehicle, customer)).length;
};

const getStatus = () => {
  fetch('/vrp/status', fetchHeaders)
    .then((response) => {
      if (!response.ok) {
        return handleErrorResponse('Get status failed', response);
      } else {
        return response.json().then((data) => showProblem(data));
      }
    })
    .catch((error) => handleClientError('Failed to process response', error));
};

const loadRandom = () => {
  fetch('/vrp/load-random', { ...fetchHeaders, method: 'POST' })
    .then((response) => {
      if (!response.ok) {
        return handleErrorResponse('Load random problem failed', response);
      } else {
        initialized = false;
        selectedVehicleFilter = 'ALL';
        depotByIdMap.clear();
        customerByIdMap.clear();
        routeGroup.clearLayers();
        customerGroup.clearLayers();
        depotGroup.clearLayers();
        return response.json().then(() => getStatus());
      }
    })
    .catch((error) => handleClientError('Failed to process response', error));
};

const loadExcel = () => {
  if (!excelFileInput.length || !excelFileInput[0].files || excelFileInput[0].files.length === 0) {
    showError('No Excel file selected.', '');
    return;
  }

  const file = excelFileInput[0].files[0];
  const formData = new FormData();
  formData.append('file', file);
  formData.append('fileName', file.name);

  fetch('/vrp/load-excel', {
    method: 'POST',
    headers: {
      'Accept': 'application/json',
    },
    body: formData,
  })
    .then((response) => {
      if (!response.ok) {
        return response.text().then((body) => {
          const message = `Load Excel problem failed (${response.status}: ${response.statusText}).`;
          showError(message, body || '');
        });
      } else {
        initialized = false;
        selectedVehicleFilter = 'ALL';
        depotByIdMap.clear();
        customerByIdMap.clear();
        routeGroup.clearLayers();
        customerGroup.clearLayers();
        depotGroup.clearLayers();
        return response.json().then(() => getStatus());
      }
    })
    .catch((error) => handleClientError('Failed to process response', error));
};

const solve = () => {
  fetch('/vrp/solve', { ...fetchHeaders, method: 'POST' })
    .then((response) => {
      if (!response.ok) {
        return handleErrorResponse('Start solving failed', response);
      } else {
        updateSolvingStatus(true);
        autoRefreshCount = 300;
        if (autoRefreshIntervalId == null) {
          autoRefreshIntervalId = setInterval(autoRefresh, 500);
        }
      }
    })
    .catch((error) => handleClientError('Failed to process response', error));
};

const stopSolving = () => {
  fetch('/vrp/stopSolving', { ...fetchHeaders, method: 'POST' })
    .then((response) => {
      if (!response.ok) {
        return handleErrorResponse('Stop solving failed', response);
      } else {
        updateSolvingStatus(false);
        getStatus();
      }
    })
    .catch((error) => handleClientError('Failed to process response', error));
};

const formatErrorResponseBody = (body) => {
  try {
    const json = JSON.parse(body.replace(/\t/g, '  '));
    return `${json.details}\n${json.stack}`;
  } catch (e) {
    return body;
  }
};

const handleErrorResponse = (title, response) => {
  return response.text()
    .then((body) => {
      const message = `${title} (${response.status}: ${response.statusText}).`;
      const stackTrace = body ? formatErrorResponseBody(body) : '';
      showError(message, stackTrace);
    });
};

const handleClientError = (title, error) => {
  console.error(error);
  showError(`${title}.`,
    error.stack && error.stack.startsWith(error.name)
      ? error.stack
      : `${error.name}: ${error.message}\n    ${(error.stack || '').replace(/\n/g, '\n    ')}`);
};

const showError = (message, stackTrace) => {
  const notification = $(`<div class="toast shadow rounded-lg" role="alert" style="min-width: 30rem"/>`)
    .append($(
      `<div class="toast-header bg-danger">
<strong class="mr-auto text-dark">Error</strong>
<button type="button" class="ml-2 mb-1 close" data-dismiss="toast">
<span>&times;</span>
</button>
</div>`))
    .append($(`<div class="toast-body"/>`)
      .append($(`<p/>`).text(message))
      .append($(`<pre/>`)
        .append($(`<code/>`).text(stackTrace)),
      ),
    );
  $('#notificationPanel').append(notification);
  notification.toast({ autohide: false });
  notification.toast('show');
};

const updateSolvingStatus = (solving) => {
  if (solving) {
    solveButton.hide();
    stopSolvingButton.show();
  } else {
    autoRefreshCount = 0;
    solveButton.show();
    stopSolvingButton.hide();
  }
};

const autoRefresh = () => {
  getStatus();
  autoRefreshCount--;
  if (autoRefreshCount <= 0) {
    clearInterval(autoRefreshIntervalId);
    autoRefreshIntervalId = null;
  }
};

const depotPopupContent = (depot, color) => `<h5>${depot.name}</h5>
<ul class="list-unstyled">
<li><span style="background-color: ${color}; display: inline-block; width: 12px; height: 12px; text-align: center"></span> ${color}</li>
</ul>`;

const customerPopupContent = (customer) => `<h5>Customer ${customer.id}</h5>
Demand: ${customer.demand}<br/>
Accessibility: ${customer.accessibility}<br/>
Voltage: ${customer.voltage || 'Unknown'}<br/>
Milk type: ${customer.milkType || 'Unknown'}`;

const getDepotMarker = ({ id, location }) => {
  let marker = depotByIdMap.get(id);
  if (marker) {
    return marker;
  }
  marker = L.marker(location);
  marker.addTo(depotGroup).bindPopup();
  depotByIdMap.set(id, marker);
  return marker;
};

const getCustomerMarker = ({ id, location }) => {
  let marker = customerByIdMap.get(id);
  if (marker) {
    return marker;
  }
  marker = L.circleMarker(location);
  marker.addTo(customerGroup).bindPopup();
  customerByIdMap.set(id, marker);
  return marker;
};

const getVehicleViolationCount = (vehicle) => {
  const customerList = vehicle.customerList || [];
  return customerList.filter((customer) =>
    customer.accessibility === 'SOLO' && vehicle.type === 'CITERNE'
  ).length;
};

const isVehicleVisible = (vehicle) => {
  return selectedVehicleFilter === 'ALL' || String(vehicle.id) === String(selectedVehicleFilter);
};

const updateVehicleFilterOptions = (vehicles) => {
  if (!vehicleFilter) {
    return;
  }

  const previousValue = selectedVehicleFilter;
  vehicleFilter.empty();
  vehicleFilter.append('<option value="ALL">All vehicles</option>');
  vehicles.forEach((vehicle) => {
    vehicleFilter.append(`<option value="${vehicle.id}">Vehicle ${vehicle.id} (${vehicle.type || 'unknown'})</option>`);
  });
  const stillExists = previousValue === 'ALL' || vehicles.some((vehicle) => String(vehicle.id) === String(previousValue));
  selectedVehicleFilter = stillExists ? previousValue : 'ALL';
  vehicleFilter.val(selectedVehicleFilter);
};

const isValidLatLng = (point) => Array.isArray(point)
  && point.length >= 2
  && Number.isFinite(Number(point[0]))
  && Number.isFinite(Number(point[1]));

const normalizeRoutePoints = (route) => (Array.isArray(route) ? route : [])
  .filter(isValidLatLng)
  .map((point) => [Number(point[0]), Number(point[1])]);

const buildOsrmCoordinateString = (routePoints) =>
  routePoints.map(([lat, lng]) => `${lng},${lat}`).join(';');

const buildRouteCacheKey = (routePoints) =>
  routePoints.map(([lat, lng]) => `${lat},${lng}`).join('|');

const fetchOsrmGeometry = async (routePoints) => {
  const normalizedRoute = normalizeRoutePoints(routePoints);

  if (normalizedRoute.length < 2) {
    return normalizedRoute;
  }

  const cacheKey = buildRouteCacheKey(normalizedRoute);
  if (osrmRouteCache.has(cacheKey)) {
    return osrmRouteCache.get(cacheKey);
  }

  const coordinates = buildOsrmCoordinateString(normalizedRoute);
  const url = `${OSRM_ROUTE_BASE_URL}${coordinates}?overview=full&geometries=geojson`;

  const response = await fetch(url, { method: 'GET', headers: { Accept: 'application/json' } });
  if (!response.ok) {
    throw new Error(`OSRM route failed (${response.status}: ${response.statusText})`);
  }

  const data = await response.json();
  const geometryCoordinates = data
    && Array.isArray(data.routes)
    && data.routes.length > 0
    && data.routes[0].geometry
    && Array.isArray(data.routes[0].geometry.coordinates)
    ? data.routes[0].geometry.coordinates
    : null;

  if (!geometryCoordinates || geometryCoordinates.length < 2) {
    throw new Error('OSRM route returned no geometry');
  }

  const leafletCoordinates = geometryCoordinates.map(([lng, lat]) => [lat, lng]);
  osrmRouteCache.set(cacheKey, leafletCoordinates);
  return leafletCoordinates;
};

const drawVehicleRoute = async (vehicle, renderVersion) => {
  const routePoints = normalizeRoutePoints(vehicle.route);

  if (routePoints.length < 2) {
    return;
  }

  try {
    const geometry = await fetchOsrmGeometry(routePoints);
    if (renderVersion !== routeRenderVersion) {
      return;
    }
    L.polyline(geometry, { color: colorByVehicle(vehicle) }).addTo(routeGroup);
  } catch (error) {
    console.error(error);
    if (renderVersion !== routeRenderVersion) {
      return;
    }
    L.polyline(routePoints, { color: colorByVehicle(vehicle) }).addTo(routeGroup);
  }
};

const refreshMapFromFilter = async () => {
  if (!lastSolution) {
    return;
  }

  const currentRenderVersion = ++routeRenderVersion;
  const solution = lastSolution;
  const vehicles = solution.vehicleList || [];
  const customers = solution.customerList || [];

  routeGroup.clearLayers();

  const visibleCustomerIds = new Set();
  const routeDrawPromises = [];

  vehicles.forEach((vehicle) => {
    if (!isVehicleVisible(vehicle)) {
      return;
    }

    routeDrawPromises.push(drawVehicleRoute(vehicle, currentRenderVersion));

    (vehicle.customerList || []).forEach((customer) => {
      visibleCustomerIds.add(customer.id);
    });
  });

  customers.forEach((customer) => {
    const marker = getCustomerMarker(customer);
    marker.setPopupContent(customerPopupContent(customer));

    if (selectedVehicleFilter === 'ALL' || visibleCustomerIds.has(customer.id)) {
      if (!customerGroup.hasLayer(marker)) {
        marker.addTo(customerGroup);
      }
      marker.setStyle({
        opacity: 1,
        fillOpacity: 0.8,
      });
    } else {
      if (customerGroup.hasLayer(marker)) {
        customerGroup.removeLayer(marker);
      }
    }
  });

  solution.depotList.forEach((depot) => {
    const marker = getDepotMarker(depot);
    if (!depotGroup.hasLayer(marker)) {
      marker.addTo(depotGroup);
    }
  });

  await Promise.all(routeDrawPromises);
};

const showProblem = ({ solution, scoreExplanation, isSolving }) => {
  lastSolution = solution;

  if (!initialized) {
    initialized = true;
    if (Array.isArray(solution.bounds) && solution.bounds.length > 0) {
      map.fitBounds(solution.bounds);
    }
  }

  const vehicles = solution.vehicleList || [];
  const customers = solution.customerList || [];

  const soloVehicleCount = vehicles.filter((vehicle) => vehicle.type === 'SOLO').length;
  const citerneVehicleCount = vehicles.filter((vehicle) => vehicle.type === 'CITERNE').length;

  const soloCustomerCount = customers.filter((customer) => customer.accessibility === 'SOLO').length;
  const citerneCustomerCount = customers.filter((customer) => customer.accessibility === 'CITERNE').length;

  const accessibilityViolationCount = vehicles.reduce((total, vehicle) => total + getVehicleViolationCount(vehicle), 0);
  const voltageViolationCount = vehicles.reduce((total, vehicle) => total + getVehicleVoltageViolationCount(vehicle), 0);

  const allMilkStats = vehicles.map(getVehicleMilkStats);
  const mixedVehicleCount = allMilkStats.filter((stats) => stats.isMixed).length;
  const totalMinorityMilkDemand = allMilkStats.reduce((sum, stats) => sum + stats.minorityMilkDemand, 0);

  updateVehicleFilterOptions(vehicles);

  $('[data-toggle="tooltip-load"]').tooltip('dispose');
  vehiclesTable.children().remove();
  vehicles.forEach((vehicle) => {
    const { id, capacity, totalDemand, totalDistanceMeters, type, voltageCapability } = vehicle;
    const percentage = capacity > 0 ? totalDemand / capacity * 100 : 0;
    const color = colorByVehicle(vehicle);
    const violationCount = getVehicleViolationCount(vehicle);
    const voltageViolations = getVehicleVoltageViolationCount(vehicle);
    const milkStats = getVehicleMilkStats(vehicle);
    const milkBreakdown = milkStats.milkDemandByType.length
      ? milkStats.milkDemandByType.map(([milkType, demand]) => `${milkType}: ${demand}`).join('<br/>')
      : 'No milk data';

    vehiclesTable.append(`
      <tr>
        <td>
          <i class="fas fa-crosshairs" id="crosshairs-${id}"
            style="background-color: ${color}; display: inline-block; width: 1rem; height: 1rem; text-align: center">
          </i>
        </td>
        <td>Vehicle ${id}</td>
        <td>${type || 'unknown'}<br/><small>${voltageCapability || 'Unknown'}</small></td>
        <td>
          <div class="progress" data-toggle="tooltip-load" data-placement="left" data-html="true"
            title="Cargo: ${totalDemand}<br/>Capacity: ${capacity}<br/>Voltage: ${voltageCapability || 'Unknown'}<br/>Dominant milk: ${milkStats.dominantMilkType}<br/>Minority milk: ${milkStats.minorityMilkDemand}<br/>Mix percent: ${milkStats.mixPercent}%<br/>${milkBreakdown}">
            <div class="progress-bar" role="progressbar" style="width: ${percentage}%">${totalDemand}/${capacity}</div>
          </div>
          <div style="font-size: 11px; margin-top: 4px;">
            <strong>${milkStats.dominantMilkType}</strong>
            ${milkStats.isMixed ? `| Mix ${milkStats.minorityMilkDemand} (${milkStats.mixPercent}%)` : '| Pure'}
          </div>
        </td>
        <td>${formatDistance(totalDistanceMeters)}</td>
        <td>${violationCount + voltageViolations}</td>
      </tr>`);
  });
  $('[data-toggle="tooltip-load"]').tooltip();

  depotsTable.children().remove();
  solution.depotList.forEach((depot) => {
    const { id } = depot;
    const color = colorByDepot(depot);
    const marker = getDepotMarker(depot);
    marker.setIcon(defaultIcon);
    marker.setPopupContent(depotPopupContent(depot, color));
    depotsTable.append(`<tr>
      <td><i class="fas fa-crosshairs" id="crosshairs-${id}"
      style="background-color: ${color}; display: inline-block; width: 1rem; height: 1rem; text-align: center">
      </i></td><td>${depot.name}</td>
      </tr>`);
  });

  customers.forEach((customer) => {
    getCustomerMarker(customer).setPopupContent(customerPopupContent(customer));
  });

  refreshMapFromFilter();

  $('#score').text(solution.score);
  $('#scoreInfo').text(`Mixed vehicles: ${mixedVehicleCount}\nTotal minority milk demand: ${formatNumber(totalMinorityMilkDemand)}\nVoltage violations: ${voltageViolationCount}\n\n${scoreExplanation}`);
  $('#distance').text(formatDistance(solution.distanceMeters));
  $('#vehicleCount').text(vehicles.length);
  $('#soloVehicleCount').text(soloVehicleCount);
  $('#citerneVehicleCount').text(citerneVehicleCount);
  $('#customerCount').text(customers.length);
  $('#soloCustomerCount').text(soloCustomerCount);
  $('#citerneCustomerCount').text(citerneCustomerCount);
  $('#accessibilityViolationCount').text(accessibilityViolationCount + voltageViolationCount);

  updateSolvingStatus(isSolving);
};

const map = L.map('map', { doubleClickZoom: false }).setView([51.505, -0.09], 13);

const vehicleFilterControl = L.control({ position: 'topright' });

vehicleFilterControl.onAdd = function () {
  const container = L.DomUtil.create('div', 'leaflet-bar leaflet-control bg-white p-2');
  container.style.minWidth = '180px';
  container.style.boxShadow = '0 1px 5px rgba(0,0,0,0.4)';
  container.style.borderRadius = '4px';
  container.style.background = '#fff';

  container.innerHTML = `
    <div style="font-size: 12px; font-weight: 600; margin-bottom: 6px;">Map filter</div>
    <label for="vehicleFilter" style="font-size: 12px; margin-bottom: 4px; display: block;">Vehicle</label>
    <select id="vehicleFilter" class="form-control form-control-sm">
      <option value="ALL">All vehicles</option>
    </select>
  `;

  L.DomEvent.disableClickPropagation(container);
  L.DomEvent.disableScrollPropagation(container);

  return container;
};

vehicleFilterControl.addTo(map);
vehicleFilter = $('#vehicleFilter');

map.whenReady(getStatus);

L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
  maxZoom: 19,
  attribution: '&copy; <a href="https://www.openstreetmap.org/">OpenStreetMap</a> contributors',
}).addTo(map);

const customerGroup = L.layerGroup().addTo(map);
const depotGroup = L.layerGroup().addTo(map);
const routeGroup = L.layerGroup().addTo(map);

if (loadRandomButton.length) {
  loadRandomButton.click(loadRandom);
}

if (loadExcelButton.length) {
  loadExcelButton.click(loadExcel);
}

solveButton.click(solve);
stopSolvingButton.click(stopSolving);
vehicleFilter.change(() => {
  selectedVehicleFilter = vehicleFilter.val();
  refreshMapFromFilter();
});

updateSolvingStatus();
$('[data-toggle="tooltip"]').tooltip();