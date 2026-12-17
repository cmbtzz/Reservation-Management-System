<script setup lang="ts">
defineProps<{name:string}>()
const paths:Record<string,string>={
  home:'M3 3h7v8H3z M14 3h7v5h-7z M3 15h7v6H3z M14 12h7v9h-7z',
  seat:'M5 12V6Q5 3 8 3H16Q19 3 19 6V12 M4 12H20V17H4Z M6 17V21 M18 17V21',
  calendar:'M4 5H20V21H4Z M4 10H20 M8 3V7 M16 3V7 M8 15L11 18L16 13',
  building:'M3 21H21 M5 21V4L15 2V21 M15 9H20V21 M9 8H11 M9 12H11 M9 16H11',
  scan:'M3 9V4H8 M16 4H21V9 M21 15V20H16 M8 20H3V15 M3 12H21 M8 8H16 M8 16H16',
  flag:'M5 21V4Q9 1 13 4T21 4V14Q17 17 13 14T5 14',
  chart:'M3 3V21H21 M8 16V12 M13 16V6 M18 16V9',
  log:'M5 3H19V21H5Z M9 8H15 M9 12H15 M9 16H12',
  user:'M8 7a4 4 0 1 0 8 0a4 4 0 1 0 -8 0 M4 21c0-9 16-9 16 0',
  exit:'M10 4H4V20H10 M10 12H21 M16 7L21 12L16 17',
  menu:'M3 6H21 M3 12H21 M3 18H21',
  arrow:'M4 12H20 M14 6L20 12L14 18',
  book:'M12 7Q8 3 2 4V18Q8 17 12 21Q16 17 22 18V4Q16 3 12 7V21'
}
</script>
<template><svg viewBox="0 0 24 24" class="icon" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path :d="paths[name]"/></svg></template>
