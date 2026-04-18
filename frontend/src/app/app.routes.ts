import { Routes } from '@angular/router';

export const routes: Routes = [
  {
    path: 'applications/:applicationId/review/:jobId',
    loadComponent: () =>
      import('./features/document-review/pages/review-page/review-page.component')
        .then(m => m.ReviewPageComponent),
    title: 'AI Document Review  -  Digital Lending',
  },
  {
    path: 'applications/:applicationId/review',
    loadComponent: () =>
      import('./features/document-review/pages/review-page/review-page.component')
        .then(m => m.ReviewPageComponent),
    title: 'AI Document Review  -  Digital Lending',
  },
  { path: '', redirectTo: '/applications', pathMatch: 'full' },
];
