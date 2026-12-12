/* 카메라로 QR을 읽는다. jsQR(전역, /vendor/jsQR.js)을 사용. */

/** QR 내용(https://.../v/<token>)에서 인증 토큰을 꺼낸다. */
export function extractToken(text) {
  const m = String(text || '').trim().match(/\/v\/([A-Za-z0-9_-]{6,64})(?:[/?#]|$)/);
  return m ? m[1] : null;
}

/**
 * 스캔을 시작한다. onCode(text) 가 true 를 반환하면 스캔을 멈춘다.
 * 반환값: stop() 함수
 */
export async function startScanner(video, onCode) {
  if (!window.isSecureContext || !navigator.mediaDevices?.getUserMedia) {
    throw Object.assign(new Error('insecure'), { name: 'InsecureContext' });
  }
  if (typeof window.jsQR !== 'function') {
    throw Object.assign(new Error('jsQR missing'), { name: 'ScannerMissing' });
  }

  const stream = await navigator.mediaDevices.getUserMedia({
    audio: false,
    video: { facingMode: { ideal: 'environment' }, width: { ideal: 1280 }, height: { ideal: 720 } },
  });
  video.setAttribute('playsinline', '');
  video.muted = true;
  video.srcObject = stream;
  await video.play().catch(() => {});

  const canvas = document.createElement('canvas');
  const ctx = canvas.getContext('2d', { willReadFrequently: true });
  let stopped = false;
  let timer = null;

  const stop = () => {
    if (stopped) return;
    stopped = true;
    clearTimeout(timer);
    stream.getTracks().forEach((t) => t.stop());
    video.srcObject = null;
  };

  const tick = () => {
    if (stopped) return;
    if (video.readyState >= 2 && video.videoWidth) {
      const scale = Math.min(1, 720 / Math.max(video.videoWidth, video.videoHeight));
      const w = Math.round(video.videoWidth * scale);
      const h = Math.round(video.videoHeight * scale);
      if (canvas.width !== w) canvas.width = w;
      if (canvas.height !== h) canvas.height = h;
      ctx.drawImage(video, 0, 0, w, h);
      const img = ctx.getImageData(0, 0, w, h);
      const code = window.jsQR(img.data, w, h, { inversionAttempts: 'dontInvert' });
      if (code?.data && onCode(code.data) === true) {
        stop();
        return;
      }
    }
    timer = setTimeout(tick, 120);
  };
  tick();
  return stop;
}

export function cameraErrorMessage(err) {
  switch (err?.name) {
    case 'InsecureContext':
      return '카메라는 <b>https://</b> 주소에서만 켤 수 있어요. 진행자에게 문의해 주세요.';
    case 'NotAllowedError':
    case 'SecurityError':
      return '카메라 권한이 거부되었어요. 브라우저 설정에서 카메라 권한을 허용한 뒤 다시 시도해 주세요.<br><small>또는 휴대폰 기본 카메라 앱으로 상대방의 QR을 찍어도 인증할 수 있어요.</small>';
    case 'NotFoundError':
    case 'OverconstrainedError':
      return '사용할 수 있는 카메라를 찾지 못했어요.';
    case 'NotReadableError':
      return '다른 앱이 카메라를 사용 중이에요. 다른 앱을 닫고 다시 시도해 주세요.';
    case 'ScannerMissing':
      return 'QR 인식 모듈을 불러오지 못했어요. 페이지를 새로고침해 주세요.';
    default:
      return '카메라를 켜지 못했어요. 휴대폰 기본 카메라 앱으로 상대방의 QR을 찍어도 인증할 수 있어요.';
  }
}
