<script setup>
defineProps({
  name: { type: String, required: true },
  size: { type: [Number, String], default: 20 }
})
</script>

<template>
  <svg
    :width="size"
    :height="size"
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    stroke-width="1.8"
    stroke-linecap="round"
    stroke-linejoin="round"
    aria-hidden="true"
  >
    <template v-if="name === 'chevron-left'"><path d="M15 5l-7 7 7 7" /></template>
    <template v-else-if="name === 'chevron-right'"><path d="M9 5l7 7-7 7" /></template>
    <template v-else-if="name === 'refresh'"><path d="M20 12a8 8 0 1 1-2.34-5.66" /><path d="M20 4v6h-6" /></template>
    <template v-else-if="name === 'sliders'">
      <path d="M4 7h9" /><path d="M17 7h3" /><circle cx="15" cy="7" r="2" />
      <path d="M4 17h3" /><path d="M11 17h9" /><circle cx="9" cy="17" r="2" />
    </template>
    <template v-else-if="name === 'plus'"><path d="M12 5v14M5 12h14" /></template>
    <template v-else-if="name === 'sun'"><circle cx="12" cy="12" r="4.1"/><path d="M12 2.8v2.3M12 18.9v2.3M2.8 12h2.3M18.9 12h2.3M5.5 5.5l1.6 1.6M16.9 16.9l1.6 1.6M18.5 5.5l-1.6 1.6M7.1 16.9l-1.6 1.6"/></template>
    <template v-else-if="name === 'search'"><circle cx="10.5" cy="10.5" r="6.1"/><path d="M15 15l4.4 4.4"/></template>
    <template v-else-if="name === 'close'"><path d="M6 6l12 12M18 6L6 18" /></template>
    <template v-else-if="name === 'clock'"><circle cx="12" cy="12" r="8.5" /><path d="M12 7.5V12l3 2" /></template>
    <template v-else-if="name === 'pin'"><path d="M12 21s-6-5.2-6-10a6 6 0 1 1 12 0c0 4.8-6 10-6 10z" /><circle cx="12" cy="11" r="2" /></template>
    <template v-else-if="name === 'calendar'"><rect x="4" y="5.5" width="16" height="14" rx="3" /><path d="M8 3.5v4M16 3.5v4M4 10h16" /></template>
    <template v-else-if="name === 'calendar-clock'">
      <rect x="4" y="5.5" width="16" height="14" rx="3" /><path d="M8 3.5v4M16 3.5v4M4 10h16" />
      <circle cx="15.5" cy="15" r="2.6" /><path d="M15.5 13.8V15l.9.6" />
    </template>
    <template v-else-if="name === 'calendar-minus'">
      <rect x="4" y="5.5" width="16" height="14" rx="3" /><path d="M8 3.5v4M16 3.5v4M4 10h16M9.5 15h5" />
    </template>
    <template v-else-if="name === 'tray'">
      <path d="M4 13l2.2-6.5A2 2 0 0 1 8.1 5h7.8a2 2 0 0 1 1.9 1.5L20 13v4a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2z" />
      <path d="M4 13h4.2a3.8 3.8 0 0 0 7.6 0H20" />
    </template>
    <template v-else-if="name === 'alarm'">
      <circle cx="12" cy="13" r="7" /><path d="M12 9.5V13l2.4 1.8" /><path d="M4.5 4.5l3 2.4M19.5 4.5l-3 2.4" />
    </template>
    <template v-else-if="name === 'board'">
      <rect x="3.5" y="4.5" width="5" height="15" rx="1.6" /><rect x="9.5" y="4.5" width="5" height="10" rx="1.6" /><rect x="15.5" y="4.5" width="5" height="13" rx="1.6" />
    </template>
    <template v-else-if="name === 'check'"><path d="M5 12.5l4.2 4.2L19 7" /></template>
    <template v-else-if="name === 'todo'">
      <path d="M9 6.5h11M9 12h11M9 17.5h11" /><path d="M3.8 6.5l1.3 1.3 2.4-2.4" /><path d="M3.8 12l1.3 1.3 2.4-2.4" /><path d="M3.8 17.5l1.3 1.3 2.4-2.4" />
    </template>
    <template v-else-if="name === 'grip'">
      <circle cx="9" cy="7" r="1.3" fill="currentColor" stroke="none" /><circle cx="15" cy="7" r="1.3" fill="currentColor" stroke="none" />
      <circle cx="9" cy="12" r="1.3" fill="currentColor" stroke="none" /><circle cx="15" cy="12" r="1.3" fill="currentColor" stroke="none" />
      <circle cx="9" cy="17" r="1.3" fill="currentColor" stroke="none" /><circle cx="15" cy="17" r="1.3" fill="currentColor" stroke="none" />
    </template>
    <template v-else-if="name === 'trash'">
      <path d="M4 7h16" /><path d="M9 7V5h6v2" /><path d="M6.5 7l1 12.5h9l1-12.5" /><path d="M10 11v5.5M14 11v5.5" />
    </template>
  </svg>
</template>
