import { createApp, ref, reactive, computed, nextTick } from 'vue/dist/vue.esm-bundler.js';
import { Button, ConfigProvider, Dialog, Field, Form, Icon, Uploader } from 'vant';
import 'vant/lib/index.css';
import '../../styles/report.css';
import { listAll, request } from '../../api/http.js';
import { formatTime, statusLabels } from '../../api/labels.js';
import { createQrReader, deviceFromSearch } from './device-qr.js';
import { brand } from '../brand.js';

  createApp({
    template: document.querySelector('#report-template').innerHTML,
    setup() {
      const theme = {
        primaryColor: 'var(--accent)', buttonPrimaryBackground: 'var(--accent)',
        buttonPrimaryBorderColor: 'var(--accent)', buttonDefaultColor: 'var(--ink)',
        buttonDefaultBorderColor: 'var(--control-line)', buttonBorderRadius: 'var(--button-radius)',
        cellTextColor: 'var(--ink)', cellBorderColor: 'var(--line)',
        fieldPlaceholderTextColor: 'var(--muted)', fieldErrorMessageColor: '#963c40',
        uploaderUploadBackground: 'var(--tint)'
      };
      const buildings = ref([]);
      const rooms = ref([]);
      const stages = ['待接单', '处理中', '已完成'];
      const initialForm = {
        buildingId: '', roomId: '', computerNumber: '', problem: '',
        userPhone: '', userEmail: ''
      };
      const form = reactive({ ...initialForm });
      const photos = ref([]);
      const tracking = reactive({ id: '', token: '' });
      const view = ref('home');
      const receipt = ref(null);
      const showReceipt = ref(false);
      const result = ref(null);
      const scanNote = ref('');
      const photoError = ref('');
      const reportError = ref('');
      const lookupError = ref('');
      const reportFeedback = ref(null);
      const lookupFeedback = ref(null);
      const scanVideo = ref(null);
      const scanError = ref('');
      const scanFile = ref(null);
      const scanPhotoLoading = ref(false);
      const progressPhoto = ref('');
      const progressPhotoError = ref('');
      const cameraActive = ref(false);
      const cameraStarting = ref(false);
      const directoryLoading = ref(false);
      const directoryError = ref('');
      const submitting = ref(false);
      const lookingUp = ref(false);
      let uploadedPhoto;
      let uploadedId;
      let pendingDevice;
      let directoryRequest = 0;
      let lookupRequest = 0;
      let scanSession = null;

      const selectedRoom = computed(() => rooms.value.find(room => room.id === form.roomId));
      const locationLabel = computed(() => [
        buildings.value.find(building => building.id === form.buildingId)?.name,
        selectedRoom.value?.name
      ].filter(Boolean).join(' / ') || '选择楼栋和机房');

      const copy = {
        home: ['设备报修', '扫描设备二维码，或手动选择设备。'],
        report: ['提交报修', '确认设备位置，再填写故障和联系方式。'],
        progress: ['查询进度', '输入提交报修时收到的工单号和查询码。'],
        scan: ['扫一扫', '将电脑旁的设备二维码对准取景框。']
      };
      const title = computed(() => copy[view.value][0]);
      const subtitle = computed(() => copy[view.value][1]);

      const required = message => ({ required: true, message });
      const numberRules = [required('请填写电脑编号'), {
        validator: value => /^\d+$/.test(value) && Number(value) >= 1 &&
          Boolean(selectedRoom.value) && Number(value) <= selectedRoom.value.total,
        message: () => selectedRoom.value ? `请输入 1–${selectedRoom.value.total} 之间的编号` : '请先选择机房'
      }];
      const phoneRules = [required('请填写手机号'), { pattern: /^\d{11}$/, message: '请输入 11 位手机号' }];
      const emailRules = [required('请填写邮箱'), { pattern: /^[^\s@]+@[^\s@]+\.[^\s@]+$/, message: '请输入有效的邮箱地址' }];

      const loadOptions = (path, query) => listAll(params => request('/report/locations/' + path, { query: params }), query);

      async function loadDirectory() {
        const version = ++directoryRequest;
        const device = pendingDevice;
        directoryLoading.value = true;
        directoryError.value = '';
        try {
          const entries = buildings.value.length ? buildings.value : await loadOptions('buildings');
          if (directoryRequest !== version) return;
          buildings.value = entries;
          const requestedBuilding = device?.get('buildingId') ?? String(form.buildingId);
          const building = entries.find(item => String(item.id) === requestedBuilding);
          const options = building ? await loadOptions('rooms', { buildingId: building.id }) : [];
          if (directoryRequest !== version) return;
          if (device) {
            pendingDevice = undefined;
            if (!prefillDevice(device, building, options)) {
              scanNote.value = '二维码中的设备位置无效，请手动选择。';
              return;
            }
          }
          rooms.value = options;
        } catch (error) {
          if (directoryRequest === version) directoryError.value = '设备位置加载失败。' + error.message;
        } finally {
          if (directoryRequest === version) directoryLoading.value = false;
        }
      }

      function prefillDevice(params, building, options) {
        const room = options.find(item => String(item.id) === params.get('roomId'));
        const rawNumber = params.get('computerNumber') ?? '';
        const number = Number(rawNumber);
        if (!room || !/^\d+$/.test(rawNumber) || number < 1 || number > room.total) return false;
        Object.assign(form, { buildingId: building.id, roomId: room.id, computerNumber: String(number) });
        scanNote.value = '已从二维码填入设备位置，请核对。';
        reportError.value = '';
        return true;
      }

      function go(target) {
        if (view.value === target || submitting.value) return;
        if (view.value === 'scan') stopScanner();
        if (view.value === 'progress') clearLookup();
        scanError.value = '';
        view.value = target;
        if (target === 'report' && (pendingDevice || !buildings.value.length)) loadDirectory();
        nextTick(() => {
          document.querySelector('#page-title')?.focus({ preventScroll: true });
          window.scrollTo(0, 0);
        });
      }

      function changeRoom() {
        form.computerNumber = '';
        scanNote.value = '';
        reportError.value = '';
      }

      function changeBuilding() {
        pendingDevice = undefined;
        form.roomId = '';
        rooms.value = [];
        changeRoom();
        loadDirectory();
      }

      function stopScanner() {
        if (!scanSession) return;
        clearInterval(scanSession.timer);
        scanSession.stream?.getTracks().forEach(track => track.stop());
        if (scanVideo.value) scanVideo.value.srcObject = null;
        scanSession = null;
        cameraActive.value = false;
        cameraStarting.value = false;
      }

      function openScannedDevice(device) {
        pendingDevice = device;
        go('report');
      }

      async function scanFromPhoto(event) {
        const file = event.target.files?.[0];
        event.target.value = '';
        if (!file || scanPhotoLoading.value) return;
        scanPhotoLoading.value = true;
        scanError.value = '';
        const url = URL.createObjectURL(file);
        try {
          const image = new Image();
          image.src = url;
          await image.decode();
          if (view.value !== 'scan') return;
          const read = createQrReader();
          const { device, recognized } = await read(image, image.naturalWidth, image.naturalHeight, true);
          if (view.value !== 'scan') return;
          if (device) openScannedDevice(device);
          else scanError.value = recognized ? '读到了二维码，但其中缺少有效的设备编号。'
            : '图片中未读到二维码。请选择清晰、完整的二维码图片。';
        } catch {
          if (view.value === 'scan') scanError.value = '无法读取图片，请选择 JPG 或 PNG。';
        } finally {
          URL.revokeObjectURL(url);
          scanPhotoLoading.value = false;
        }
      }

      async function startScanner() {
        if (scanSession) return;
        scanError.value = '';
        if (!navigator.mediaDevices?.getUserMedia) {
          scanError.value = window.isSecureContext
            ? '此浏览器无法调用相机，请从相册识码。'
            : '网页相机需要 HTTPS。可从相册选择二维码图片。';
          return;
        }
        const session = {};
        scanSession = session;
        cameraStarting.value = true;
        try {
          const stream = await navigator.mediaDevices.getUserMedia({
            video: { facingMode: { ideal: 'environment' }, width: { ideal: 1920 }, height: { ideal: 1080 } },
            audio: false
          });
          if (scanSession !== session) {
            stream.getTracks().forEach(track => track.stop());
            return;
          }
          session.stream = stream;
          const video = scanVideo.value;
          video.srcObject = stream;
          cameraActive.value = true;
          await video.play();
          if (scanSession !== session) return;
          const read = createQrReader();
          session.timer = setInterval(async () => {
            if (session.reading || video.readyState < 2 || !video.videoWidth || !video.videoHeight) return;
            session.reading = true;
            try {
              const { device, recognized } = await read(video, video.videoWidth, video.videoHeight);
              if (scanSession !== session) return;
              if (device) openScannedDevice(device);
              else if (recognized) scanError.value = '读到了二维码，但其中缺少有效的设备编号。';
            } catch {
              if (scanSession === session) {
                stopScanner();
                scanError.value = '无法读取相机画面，请从相册识码。';
              }
            } finally {
              session.reading = false;
            }
          }, 250);
        } catch {
          if (scanSession !== session) return;
          stopScanner();
          scanError.value = '无法打开相机，请检查相机权限，或用手机自带相机扫描。';
        } finally {
          if (scanSession === session) cameraStarting.value = false;
        }
      }

      function checkPhoto(file) {
        const accepted = ['image/png', 'image/jpeg'].includes(file.type);
        photoError.value = accepted ? '' : '请选择 JPG 或 PNG 图片。';
        return accepted;
      }

      async function submitReport() {
        if (showReceipt.value || submitting.value) return;
        submitting.value = true;
        reportError.value = '';
        const { roomId, problem, userPhone, userEmail } = form;
        const computerNumber = Number(form.computerNumber);
        const location = `${locationLabel.value} / ${String(computerNumber).padStart(3, '0')} 号机`;
        const file = photos.value[0]?.file;
        let uploading = Boolean(file);
        try {
          if (file && file !== uploadedPhoto) {
            const body = new FormData();
            body.append('file', file);
            uploadedId = (await request('/attachments', { method: 'POST', body })).id;
            uploadedPhoto = file;
          }
          uploading = false;
          const created = await request('/orders', { method: 'POST', body: {
            roomId, computerNumber, problem, userPhone, userEmail, attachmentId: file ? uploadedId : undefined
          } });
          receipt.value = { id: String(created.orderId), token: created.trackingToken, location };
          resetReport();
          showReceipt.value = true;
        } catch (error) {
          if (error.status === 409 && error.message.includes('附件')) uploadedPhoto = undefined;
          reportError.value = (uploading ? '照片上传失败，报修未提交。' : '报修未提交。') + error.message;
          nextTick(() => reportFeedback.value?.focus());
        } finally {
          submitting.value = false;
        }
      }

      function resetReport() {
        Object.assign(form, initialForm);
        photos.value = [];
        rooms.value = [];
        uploadedPhoto = uploadedId = undefined;
        photoError.value = '';
        reportError.value = '';
        scanNote.value = '';
      }

      function setTracking(order) {
        tracking.id = order.id;
        tracking.token = order.token;
        clearLookup();
      }

      function clearLookup() {
        lookupRequest++;
        lookingUp.value = false;
        lookupError.value = '';
        result.value = null;
        if (progressPhoto.value) URL.revokeObjectURL(progressPhoto.value);
        progressPhoto.value = '';
        progressPhotoError.value = '';
      }

      async function lookup() {
        if (lookingUp.value) return;
        clearLookup();
        const version = lookupRequest;
        lookingUp.value = true;
        const id = tracking.id.replace(/^#/, '');
        try {
          const endpoint = `/orders/${id}/progress`;
          const body = { trackingToken: tracking.token };
          const order = await request(endpoint, { method: 'POST', body });
          if (version !== lookupRequest) return;
          result.value = { ...order, statusLabel: statusLabels[order.status] ?? order.status };
          if (order.hasPhoto) {
            try {
              const photo = await request(endpoint + '/photo', { method: 'POST', body, as: 'blob' });
              if (version === lookupRequest) progressPhoto.value = URL.createObjectURL(photo);
            } catch {
              if (version === lookupRequest) progressPhotoError.value = '报修照片加载失败，可重新查询。';
            }
          }
        } catch (error) {
          if (version === lookupRequest) lookupError.value = error.status === 404 ? '找不到匹配的工单。请核对工单号和查询码。' : error.message;
        } finally {
          if (version === lookupRequest) {
            lookingUp.value = false;
            nextTick(() => lookupFeedback.value?.focus());
          }
        }
      }

      function openReceipt() {
        setTracking(receipt.value);
        go('progress');
        lookup();
      }

      const search = new URLSearchParams(location.search);
      const params = deviceFromSearch(search);
      if (params) {
        view.value = 'report';
        pendingDevice = params;
        loadDirectory();
      } else if (search.get('scan') === '1') {
        view.value = 'scan';
      }
      window.addEventListener('pagehide', stopScanner);
      return {
        brand, theme, buildings, rooms, form, photos, tracking, stages, view, receipt, showReceipt, result, title, subtitle,
        scanNote, photoError, reportError, lookupError, reportFeedback, lookupFeedback, selectedRoom, locationLabel,
        required, numberRules, phoneRules, emailRules, go, changeBuilding, changeRoom,
        checkPhoto, submitReport, lookup, clearLookup, openReceipt,
        directoryLoading, directoryError, loadDirectory, submitting, lookingUp,
        scanVideo, scanError, cameraActive, cameraStarting, startScanner,
        scanFile, scanPhotoLoading, scanFromPhoto, progressPhoto, progressPhotoError,
        formatTime
      };
    }
  }).use(Button).use(ConfigProvider).use(Dialog).use(Field).use(Form).use(Icon).use(Uploader).mount('#app');
